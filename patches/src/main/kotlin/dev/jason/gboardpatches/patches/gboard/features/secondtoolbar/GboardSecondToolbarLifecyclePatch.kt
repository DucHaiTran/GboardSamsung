package dev.jason.gboardpatches.patches.gboard.features.secondtoolbar

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.addInstructionsWithLabels
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.patch.BytecodePatchContext
import app.morphe.patcher.util.smali.ExternalLabel
import com.android.tools.smali.dexlib2.Opcode
import dev.jason.gboardpatches.patches.gboard.shared.GboardMethodTarget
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
        applyVoiceExtras()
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

/**
 * Voice language key (vec.aV / vec.aX) and spoken punctuation: onUpdateSelection, plus
 * LatinIme.j, where every voice typing path hands its hypothesis to the keyboard, so it can be
 * rewritten first. The mic circle shown while voice typing listens is drawn SwiftKey style.
 */
private fun BytecodePatchContext.applyVoiceExtras() {
    val micCircle = findMutableMethodOrThrow(GboardMethodTarget(
        "Lcom/google/android/libraries/inputmethod/widgets/VoiceSolidPulsatingAnimationView;",
        "onDraw", listOf("Landroid/graphics/Canvas;"), "V"))
    val drawMic = RuntimeCallId.VOICE_MIC_ICON_DRAW
    if (micCircle.implementation!!.instructions.none {
            it.isMethodReference(RuntimeAbiCatalog.abi(drawMic).reference)
        }) {
        micCircle.addInstructionsWithLabels(0, """
            ${RuntimeCallEmitter.invoke(drawMic, "p0, p1")}
            move-result v0
            if-eqz v0, :stock
            return-void
        """.trimIndent(), ExternalLabel("stock", micCircle.getInstruction(0)))
    }

    val update = findMutableMethodOrThrow(
        GboardMethodTarget("Lphr;", "onUpdateSelection", List(6) { "I" }, "V"))
    update.addCallOnce(0, RuntimeCallId.VOICE_PUNCTUATION_ON_UPDATE_SELECTION, "p0 .. p6")

    val hidden = findMutableMethodOrThrow(
        GboardMethodTarget("Lphr;", "onWindowHidden", emptyList(), "V"))
    hidden.addCallOnce(0, RuntimeCallId.VOICE_LANGUAGE_ON_KEYBOARD_CLOSED, "")

    val result = findMutableMethodOrThrow(GboardMethodTarget(
        "Lcom/google/android/apps/inputmethod/libs/latin5/LatinIme;", "j",
        listOf("Laaru;", "Lsgm;", "Ljava/lang/String;"), "V"))
    result.addCallOnce(0, RuntimeCallId.VOICE_PUNCTUATION_ON_VOICE_RESULT, "p0, p1, p2, p3", """
        move-result-object p1
        check-cast p1, Laaru;
    """.trimIndent())

    // fI() has the decoder type the last hypothesis when the mic is stopped.
    val stopping = findMutableMethodOrThrow(GboardMethodTarget(
        "Lcom/google/android/apps/inputmethod/libs/latin5/LatinIme;", "fI", emptyList(), "V"))
    stopping.addCallOnce(0, RuntimeCallId.VOICE_PUNCTUATION_ON_MIC_STOPPING, "")

    val primary = findMutableMethodOrThrow(GboardMethodTarget(
        "Lvec;", "aV", listOf("Landroid/content/Context;", "Ltgf;"), "Lsfc;"))
    val primaryInstructions = primary.implementation!!.instructions.toList()
    val last = primaryInstructions.lastIndex
    check(primaryInstructions[last].opcode == Opcode.RETURN_OBJECT) { "vec.aV shape changed" }
    primary.addCallOnce(last, RuntimeCallId.VOICE_LANGUAGE_OVERRIDE_PRIMARY, "p0", """
        move-result-object p0
        check-cast p0, Lsfc;
    """.trimIndent())

    val secondary = findMutableMethodOrThrow(GboardMethodTarget(
        "Lvec;", "aX", listOf("Landroid/content/Context;", "Ltgf;"), "Ljava/util/List;"))
    val suppress = RuntimeCallId.VOICE_LANGUAGE_SUPPRESS_SECONDARY
    if (secondary.implementation!!.instructions.none {
            it.isMethodReference(RuntimeAbiCatalog.abi(suppress).reference)
        }) {
        secondary.addInstructionsWithLabels(0, """
            ${RuntimeCallEmitter.invoke(suppress, "")}
            move-result v0
            if-eqz v0, :stock
            sget-object v0, Lwsx;->a:Lwns;
            return-object v0
        """.trimIndent(), ExternalLabel("stock", secondary.getInstruction(0)))
    }
}

/** Inserts a runtime call (and what follows it) at index unless the method already has it. */
private fun MutableMethod.addCallOnce(
    index: Int,
    call: RuntimeCallId,
    registers: String,
    after: String = "",
) {
    val reference = RuntimeAbiCatalog.abi(call).reference
    if (implementation!!.instructions.any { it.isMethodReference(reference) }) {
        return
    }
    val invoke = RuntimeCallEmitter.invoke(call, registers)
    addInstructions(index, if (after.isEmpty()) invoke else "$invoke\n$after")
}
