package dev.jason.gboardpatches.patches.gboard.features.swiftkeyskin

import app.morphe.patcher.extensions.InstructionExtensions.addInstruction
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import dev.jason.gboardpatches.patches.gboard.shared.GboardMethodTarget
import dev.jason.gboardpatches.patches.gboard.shared.addHelperMethodIfMissing
import dev.jason.gboardpatches.patches.gboard.shared.findMutableMethodOrThrow
import dev.jason.gboardpatches.patches.gboard.shared.gboardPatchesExtensionCarrierPatch
import dev.jason.gboardpatches.patches.gboard.shared.runtimeabi.RuntimeCallEmitter
import dev.jason.gboardpatches.patches.gboard.shared.runtimeabi.RuntimeCallId
import dev.jason.gboardpatches.patches.shared.Constants.COMPATIBILITY_GBOARD

private const val SOFT_KEYBOARD_VIEW =
    "Lcom/google/android/libraries/inputmethod/widgets/SoftKeyboardView;"

/**
 * SwiftKey look: lets GboardSwiftKeySkinRuntime lower the default height of the key area.
 * SoftKeyboardView (Gboard 18.5.4) keeps it in "ab" (the height the layout asks for) and "c" (the
 * inflated height); x() and y() are the only readers, and everything else, the user's resize ratio
 * included, multiplies what they return.
 */
internal val gboardSwiftKeySkinHeightPatch = bytecodePatch(
    description = "The SwiftKey look gets SwiftKey's key height.",
) {
    compatibleWith(COMPATIBILITY_GBOARD)
    dependsOn(gboardPatchesExtensionCarrierPatch)
    execute {
        for ((method, field) in listOf("x" to "ab", "y" to "c")) {
            val helper = "morpheDefaultHeight_$field"
            addHelperMethodIfMissing(SOFT_KEYBOARD_VIEW, helper, emptyList(), "I",
                AccessFlags.PUBLIC.value or AccessFlags.FINAL.value, 2, """
                    iget v0, p0, $SOFT_KEYBOARD_VIEW->$field:I
                    ${RuntimeCallEmitter.invoke(RuntimeCallId.SWIFTKEY_SKIN_DEFAULT_HEIGHT, "p0, v0")}
                    move-result v0
                    return v0
                """)
            findMutableMethodOrThrow(
                GboardMethodTarget(SOFT_KEYBOARD_VIEW, method, emptyList(), "I"),
            ).readThroughHelper(field, helper)
        }
    }
}

/** Replaces "iget vX, p0, field" with a call of the helper that returns the adjusted value. */
private fun MutableMethod.readThroughHelper(field: String, helper: String) {
    val instructions = implementation!!.instructions.toList()
    val index = instructions.indexOfFirst { instruction ->
        instruction.opcode == Opcode.IGET &&
            ((instruction as ReferenceInstruction).reference as? FieldReference)?.let {
                it.definingClass == SOFT_KEYBOARD_VIEW && it.name == field && it.type == "I"
            } == true
    }

    check(index >= 0) { "SoftKeyboardView.$name no longer reads $field" }
    val read = instructions[index] as TwoRegisterInstruction
    replaceInstruction(index, "invoke-virtual {v${read.registerB}}, $SOFT_KEYBOARD_VIEW->$helper()I")
    addInstruction(index + 1, "move-result v${read.registerA}")
}
