package dev.jason.gboardpatches.extension.accesspointcount;

import org.junit.Assert;
import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import dev.jason.gboardpatches.extension.settings.GboardPatchesSettingsContract;

public final class GboardAccessPointCountSettingsFeatureTest {
    @Test
    public void screenMatchesTheRequestedThreeRowsAndCaptionlessPreview() {
        GboardAccessPointCountSettingsFeature feature = testFeature();
        GboardPatchesSettingsContract.Screen screen = feature.buildScreenForState(
                null,
                new GboardAccessPointCountSettings.Snapshot(false, 6),
                value -> { },
                value -> true,
                "right",
                value -> true);

        Assert.assertEquals("Main toolbar", feature.getEntryTitle());
        Assert.assertEquals("", feature.getEntrySummary());
        Assert.assertEquals(GboardPatchesSettingsContract.PanelStyle.FLAT,
                screen.getPanelStyle());
        List<GboardPatchesSettingsContract.Row> rows = screen.getRows();
        Assert.assertEquals(3, rows.size());
        Assert.assertTrue(rows.get(1) instanceof GboardPatchesSettingsContract.ToggleRow);
        Assert.assertTrue(rows.get(2) instanceof GboardPatchesSettingsContract.SelectorRow);

        GboardPatchesSettingsContract.SelectorRow alignment =
                (GboardPatchesSettingsContract.SelectorRow) rows.get(0);
        Assert.assertEquals("Button alignment", alignment.getTitle());
        Assert.assertEquals("Right", alignment.getCurrentValue());

        GboardPatchesSettingsContract.ToggleRow toggle =
                (GboardPatchesSettingsContract.ToggleRow) rows.get(1);
        Assert.assertEquals("Enable", toggle.getTitle());
        Assert.assertEquals("Force-stop and restart Gboard for the change to take effect.",
                toggle.getSummary());
        Assert.assertFalse(toggle.isChecked());

        GboardPatchesSettingsContract.SelectorRow count =
                (GboardPatchesSettingsContract.SelectorRow) rows.get(2);
        Assert.assertEquals("Count", count.getTitle());
        Assert.assertEquals("6", count.getCurrentValue());
        Assert.assertTrue(count.isEnabled());

        GboardPatchesSettingsContract.PreviewSpec preview = toggle.getPreviewSpec();
        Assert.assertNotNull(preview);
        Assert.assertEquals("", preview.getMessage());
        Assert.assertEquals(1, preview.getMediaItems().size());
        GboardPatchesSettingsContract.PreviewImage image =
                (GboardPatchesSettingsContract.PreviewImage) preview.getMediaItems().get(0);
        Assert.assertEquals("settings-previews/accesspointcount/enabled.png",
                image.getAssetPath());
        Assert.assertEquals("", image.getCaption());
        Assert.assertTrue(Files.exists(Path.of(
                "..", "..", "patches", "src", "main", "resources",
                image.getAssetPath())));
    }

    @Test
    public void countValidatorAcceptsOnlyThreeThroughEight() {
        GboardAccessPointCountSettingsFeature feature = testFeature();

        Assert.assertEquals(3, feature.validateCount(3));
        Assert.assertEquals(6, feature.validateCount(6));
        Assert.assertEquals(8, feature.validateCount(8));
        assertRejected(feature, 2);
        assertRejected(feature, 9);
    }

    @Test
    public void settingsTextMatchesTheRequestedEnglishAndRussianCopy()
            throws Exception {
        String source = new String(
                Files.readAllBytes(
                        Path.of("src/main/settings-text/gboard_settings_text.xml")),
                StandardCharsets.UTF_8);

        Assert.assertTrue(source.contains(
                "<translation locale=\"ru\">Главная панель инструментов</translation>"));
        Assert.assertTrue(source.contains(
                "<translation locale=\"ru\">"
                        + "Принудительно остановите и перезапустите Gboard, чтобы изменение вступило в силу.</translation>"));
        Assert.assertTrue(source.contains(
                "<translation locale=\"ru\">Максимум значков</translation>"));
        Assert.assertTrue(source.contains(
                "<translation locale=\"en\">Main toolbar</translation>"));
        Assert.assertTrue(source.contains(
                "<translation locale=\"en\">Maximum buttons</translation>"));
    }

    private static void assertRejected(GboardAccessPointCountSettingsFeature feature,
            int value) {
        try {
            feature.validateCount(value);
            Assert.fail("Expected invalid count: " + value);
        } catch (IllegalArgumentException expected) {
            Assert.assertEquals("Count error", expected.getMessage());
        }
    }

    private static GboardAccessPointCountSettingsFeature testFeature() {
        return new GboardAccessPointCountSettingsFeature(
                "Main toolbar",
                "",
                "Gboard",
                "Error",
                "Error summary",
                "Behavior",
                "Enable",
                "Force-stop and restart Gboard for the change to take effect.",
                "Count",
                "Count summary",
                "3-8",
                "Count error",
                new GboardAccessPointCountSettingsFeature.AlignmentText(
                        "Button alignment",
                        "Alignment summary",
                        new String[] {"Default", "Left", "Center", "Right", "Spread"}));
    }
}
