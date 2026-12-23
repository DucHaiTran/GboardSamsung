package dev.jason.gboardpatches.patches.gboard.features.secondtoolbar

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.addInstructionsWithLabels
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.util.smali.ExternalLabel
import com.android.tools.smali.dexlib2.Opcode
import dev.jason.gboardpatches.patches.gboard.shared.GboardMethodTarget
import dev.jason.gboardpatches.patches.gboard.shared.findMutableMethodOrThrow
import dev.jason.gboardpatches.patches.gboard.shared.gboardPatchesExtensionCarrierPatch
import dev.jason.gboardpatches.patches.gboard.shared.isMethodReference
import dev.jason.gboardpatches.patches.gboard.shared.runtimeabi.RuntimeAbiCatalog
import dev.jason.gboardpatches.patches.gboard.shared.runtimeabi.RuntimeCallEmitter
import dev.jason.gboardpatches.patches.gboard.shared.runtimeabi.RuntimeCallId
import dev.jason.gboardpatches.patches.shared.Constants.COMPATIBILITY_GBOARD

/** KeyboardEditingViewHelper (Gboard 18.5.4) and its floating keyboard variant. */
private const val EDITING_HELPER = "Lpqc;"
private const val FLOATING_HELPER = "Lppa;"

/**
 * Makes the resize overlay count the second toolbar row. In pqc, "w" is the keyboard view, "s" the
 * area the overlay may cover, "p" and "q" its highest and lowest height; y() turns the overlay's
 * height into the key height ratio when the finger is lifted. The floating keyboard scales as a
 * whole and does not use y().
 */
internal val gboardSecondToolbarResizePatch = bytecodePatch(
    description = "The resize overlay counts the second toolbar row.",
) {
    compatibleWith(COMPATIBILITY_GBOARD)
    dependsOn(gboardPatchesExtensionCarrierPatch)
    execute {
        val withoutRow = RuntimeCallId.SECOND_TOOLBAR_RESIZE_HEIGHT
        val apply = findMutableMethodOrThrow(GboardMethodTarget(
            EDITING_HELPER, "y", listOf("I", "I", "I", "I", "I", "Z"), "V"))
        if (apply.implementation!!.instructions.none {
                it.isMethodReference(RuntimeAbiCatalog.abi(withoutRow).reference)
            }) {
            apply.addInstructions(0, """
                iget-object v0, p0, $EDITING_HELPER->w:Landroid/view/View;
                ${RuntimeCallEmitter.invoke(withoutRow, "v0, p2")}
                move-result p2
            """.trimIndent())
        }

        val limits = RuntimeCallId.SECOND_TOOLBAR_RESIZE_LIMITS
        val create = findMutableMethodOrThrow(GboardMethodTarget(
            EDITING_HELPER, "<init>", listOf("Lpqb;"), "V"))
        val instructions = create.implementation!!.instructions.toList()
        if (instructions.none {
                it.isMethodReference(RuntimeAbiCatalog.abi(limits).reference)
            }) {
            val end = instructions.lastIndex
            check(instructions[end].opcode == Opcode.RETURN_VOID) { "pqc constructor changed" }
            create.addInstructionsWithLabels(end, """
                instance-of v0, p0, $FLOATING_HELPER
                if-nez v0, :stock
                iget-object v0, p0, $EDITING_HELPER->w:Landroid/view/View;
                iget-object v1, p0, $EDITING_HELPER->s:Landroid/graphics/Rect;
                ${RuntimeCallEmitter.invoke(limits, "v0, v1")}
                move-result v0
                iget v1, p0, $EDITING_HELPER->p:I
                add-int/2addr v1, v0
                iput v1, p0, $EDITING_HELPER->p:I
                iget v1, p0, $EDITING_HELPER->q:I
                add-int/2addr v1, v0
                iput v1, p0, $EDITING_HELPER->q:I
            """.trimIndent(), ExternalLabel("stock", create.getInstruction(end)))
        }
    }
}
