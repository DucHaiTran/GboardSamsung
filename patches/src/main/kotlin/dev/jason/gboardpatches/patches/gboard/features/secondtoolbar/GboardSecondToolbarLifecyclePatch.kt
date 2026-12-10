package dev.jason.gboardpatches.patches.gboard.features.secondtoolbar

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import dev.jason.gboardpatches.patches.gboard.features.editingaccesspoints.GboardEditingAccessPointsTargets
import dev.jason.gboardpatches.patches.gboard.shared.applyVoidExitLifecycleDelegate
import dev.jason.gboardpatches.patches.gboard.shared.findMutableMethodOrThrow
import dev.jason.gboardpatches.patches.gboard.shared.gboardPatchesExtensionCarrierPatch
import dev.jason.gboardpatches.patches.gboard.shared.isMethodReference
import dev.jason.gboardpatches.patches.gboard.shared.runtimeabi.RuntimeAbiCatalog
import dev.jason.gboardpatches.patches.gboard.shared.runtimeabi.RuntimeCallEmitter
import dev.jason.gboardpatches.patches.gboard.shared.runtimeabi.RuntimeCallId
import dev.jason.gboardpatches.patches.shared.Constants.COMPATIBILITY_GBOARD

/** Ported from GLYPHCHEMY: same input-session hooks as Toolbar Editing Buttons. */
internal val gboardSecondToolbarLifecyclePatch = bytecodePatch(
    description = "Second Toolbar Row input session lifecycle.",
) {
    compatibleWith(COMPATIBILITY_GBOARD)
    dependsOn(gboardPatchesExtensionCarrierPatch)
    execute {
        GboardEditingAccessPointsTargets.validate(this)
        GboardEditingAccessPointsTargets.resetMethods.forEach { target ->
            findMutableMethodOrThrow(target).applySecondToolbarSessionEnd()
        }
        findMutableMethodOrThrow(GboardEditingAccessPointsTargets.startView)
            .applyVoidExitLifecycleDelegate(RuntimeCallId.SECOND_TOOLBAR_START, "p0 .. p0")
    }
}

private fun MutableMethod.applySecondToolbarSessionEnd() {
    val call = RuntimeCallId.SECOND_TOOLBAR_END
    val reference = RuntimeAbiCatalog.abi(call).reference
    val instructions = implementation?.instructions ?: error("Missing lifecycle implementation")
    if (instructions.any { it.isMethodReference(reference) }) {
        return
    }
    addInstructions(0, RuntimeCallEmitter.invoke(call, ""))
}
