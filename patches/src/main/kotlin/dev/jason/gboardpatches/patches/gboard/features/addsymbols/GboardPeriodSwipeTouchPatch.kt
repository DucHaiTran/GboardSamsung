package dev.jason.gboardpatches.patches.gboard.features.addsymbols

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.addInstructionsWithLabels
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patcher.util.smali.ExternalLabel
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import dev.jason.gboardpatches.patches.gboard.shared.GboardMethodTarget
import dev.jason.gboardpatches.patches.gboard.shared.findMutableMethodOrThrow
import dev.jason.gboardpatches.patches.gboard.shared.gboardPatchesExtensionCarrierPatch
import dev.jason.gboardpatches.patches.gboard.shared.isMethodReference
import dev.jason.gboardpatches.patches.gboard.shared.runtimeabi.RuntimeAbiCatalog
import dev.jason.gboardpatches.patches.gboard.shared.runtimeabi.RuntimeCallEmitter
import dev.jason.gboardpatches.patches.gboard.shared.runtimeabi.RuntimeCallId
import dev.jason.gboardpatches.patches.shared.Constants.COMPATIBILITY_GBOARD

private const val ACTION_DEF = "Lcom/google/android/libraries/inputmethod/metadata/ActionDef;"
private const val SOFT_KEY_DEF = "Lcom/google/android/libraries/inputmethod/metadata/SoftKeyDef;"
private const val SOFT_KEY_VIEW = "Lcom/google/android/libraries/inputmethod/widgets/SoftKeyView;"

/**
 * Touch hooks for swiping the period key (GboardPeriodSwipeRuntime); the key definition itself
 * is patched by the Custom Symbols soft-key hook. Names are those of Gboard 18.5.4; see
 * docs/dev/period-key-swipe.md for what each method does and how to find it again.
 */
internal val gboardPeriodSwipeTouchPatch = bytecodePatch(
    description = "Swiping the period key opens its long-press popup at once.",
) {
    compatibleWith(COMPATIBILITY_GBOARD)
    dependsOn(gboardPatchesExtensionCarrierPatch)
    execute {
        // qin.n: the finger's touch switches to another action. A period-key swipe opens the
        // long-press popup instead.
        val switchAction = findMutableMethodOrThrow(GboardMethodTarget(
            "Lqin;", "n", listOf(ACTION_DEF, "Z", "Z", "Z", "J", "I"), "V"))
        switchAction.addEarlyExitOnce(RuntimeCallId.PERIOD_SWIPE_OPEN_POPUP_FOR_SLIDE,
            "p0 .. p1", "return-void")

        // qin.G: the finger lifts over an open popup; make sure a swipe's popup has a pick.
        val liftOverPopup = findMutableMethodOrThrow(GboardMethodTarget(
            "Lqin;", "G", listOf("Landroid/view/MotionEvent;", SOFT_KEY_DEF, "I", "I"), "Z"))
        liftOverPopup.addPopupPickOnce()

        // LatinGestureMotionEventHandler.p: may a glide stroke start on this key?
        val gestureStart = findMutableMethodOrThrow(GboardMethodTarget(
            "Lcom/google/android/apps/inputmethod/libs/latin5/handler/LatinGestureMotionEventHandler;",
            "p", listOf(SOFT_KEY_VIEW), "Z"))
        gestureStart.addEarlyExitOnce(RuntimeCallId.PERIOD_SWIPE_BLOCKS_GESTURE, "p1", """
            const/4 v0, 0x0
            return v0
        """.trimIndent())
    }
}

private fun MutableMethod.hasCall(call: RuntimeCallId): Boolean {
    val reference = RuntimeAbiCatalog.abi(call).reference
    return implementation!!.instructions.any { it.isMethodReference(reference) }
}

/** At the start: call the runtime, and when it returns true run exit instead of the method. */
private fun MutableMethod.addEarlyExitOnce(call: RuntimeCallId, registers: String, exit: String) {
    if (hasCall(call)) return
    addInstructionsWithLabels(0, """
        ${RuntimeCallEmitter.invoke(call, registers)}
        move-result v0
        if-eqz v0, :stock
        $exit
    """.trimIndent(), ExternalLabel("stock", getInstruction(0)))
}

/** Just before qin.G reads the popup's pick (qsl.f), let the runtime fill it in. */
private fun MutableMethod.addPopupPickOnce() {
    val call = RuntimeCallId.PERIOD_SWIPE_PICK_SLIDE_POPUP
    if (hasCall(call)) return
    val instructions = implementation!!.instructions.toList()
    val index = instructions.indexOfFirst { instruction ->
        instruction.opcode == Opcode.IGET_OBJECT &&
            ((instruction as ReferenceInstruction).reference as? FieldReference)?.let {
                it.definingClass == "Lqsl;" && it.name == "f" && it.type == "Lqbc;"
            } == true
    }
    check(index >= 0) { "qin.G no longer reads qsl.f" }
    val popup = (instructions[index] as TwoRegisterInstruction).registerB
    addInstructions(index, RuntimeCallEmitter.invoke(call, "p0, v$popup"))
}
