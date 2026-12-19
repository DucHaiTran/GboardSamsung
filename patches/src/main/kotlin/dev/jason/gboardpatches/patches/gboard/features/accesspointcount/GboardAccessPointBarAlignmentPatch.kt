package dev.jason.gboardpatches.patches.gboard.features.accesspointcount

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.bytecodePatch
import com.android.tools.smali.dexlib2.Opcode
import dev.jason.gboardpatches.patches.gboard.shared.GboardMethodTarget
import dev.jason.gboardpatches.patches.gboard.shared.findMutableMethodOrThrow
import dev.jason.gboardpatches.patches.gboard.shared.gboardPatchesExtensionCarrierPatch
import dev.jason.gboardpatches.patches.gboard.shared.isMethodReference
import dev.jason.gboardpatches.patches.gboard.shared.runtimeabi.RuntimeAbiCatalog
import dev.jason.gboardpatches.patches.gboard.shared.runtimeabi.RuntimeCallEmitter
import dev.jason.gboardpatches.patches.gboard.shared.runtimeabi.RuntimeCallId
import dev.jason.gboardpatches.patches.shared.Constants.COMPATIBILITY_GBOARD

/** Left/centre/right alignment of the main toolbar: applied after AccessPointsBar lays out. */
internal val gboardAccessPointBarAlignmentPatch = bytecodePatch(
    description = "Main toolbar button alignment.",
) {
    compatibleWith(COMPATIBILITY_GBOARD)
    dependsOn(gboardPatchesExtensionCarrierPatch)
    execute {
        val onLayout = findMutableMethodOrThrow(GboardMethodTarget(
            "Lcom/google/android/libraries/inputmethod/accesspoint/widget/AccessPointsBar;",
            "onLayout", listOf("Z", "I", "I", "I", "I"), "V"))
        val call = RuntimeCallId.ACCESS_POINT_BAR_AFTER_LAYOUT
        val instructions = onLayout.implementation!!.instructions.toList()
        if (instructions.none { it.isMethodReference(RuntimeAbiCatalog.abi(call).reference) }) {
            check(instructions.last().opcode == Opcode.RETURN_VOID) {
                "AccessPointsBar.onLayout shape changed"
            }
            onLayout.addInstructions(
                instructions.lastIndex,
                RuntimeCallEmitter.invoke(call, "p0 .. p0"),
            )
        }
    }
}
