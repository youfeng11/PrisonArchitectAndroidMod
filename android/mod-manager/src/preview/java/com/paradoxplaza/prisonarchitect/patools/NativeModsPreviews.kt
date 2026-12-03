package com.paradoxplaza.prisonarchitect.patools

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.tooling.preview.Preview
import java.nio.file.Paths

private val sampleMods = listOf(
    sampleMod("Garden Furniture", loadPosition = 1, warning = ModDlcWarning(listOf("Going Green"), emptyList())),
    sampleMod("Additional Guard Uniforms", loadPosition = 0),
    sampleMod("Clearer Signs", loadPosition = -1, warning = ModDlcWarning(emptyList(), listOf("data/materials_dlc.txt"))),
)

private val previewActions = NativeModsActions(
    openRepository = {},
    downloadWorkshop = {},
    showWorkshop = {},
    searchWorkshop = {},
    sortWorkshop = {},
    pageWorkshop = {},
    retryListing = {},
    showWorkshopDetails = { _, _ -> },
    pickMod = {},
    refresh = {},
    enable = { _, _ -> },
    move = { _, _ -> },
    remove = {},
    play = {},
)

@Preview(name = "Empty mod list", widthDp = 390, heightDp = 760)
@Composable
private fun EmptyModListPreview() {
    NativeModsPreview(NativeModsUiState(loaded = true, mods = emptyList()))
}

@Preview(name = "Installed mods", widthDp = 390, heightDp = 760, locale = "zh")
@Composable
private fun InstalledModsPreview() {
    NativeModsPreview(NativeModsUiState(loaded = true, mods = sampleMods, needsRestart = true))
}

@Preview(name = "Replace an installed mod", widthDp = 390, heightDp = 760, locale = "zh")
@Composable
private fun ReplaceInstalledModPreview() {
    NativeModsPreview(NativeModsUiState(loaded = true, mods = sampleMods, busy = true)) {
        val mod = sampleMods.first()
        ModInstallDialog(mod.name, mod.dlcWarning, replacing = true, onConfirm = {}, onDismiss = {})
    }
}

@Composable
private fun NativeModsPreview(state: NativeModsUiState, dialog: @Composable () -> Unit = {}) {
    NativeModsTheme {
        dialog()
        NativeModsScreen(state, previewActions, remember { SnackbarHostState() })
    }
}

private fun sampleMod(name: String, loadPosition: Int, warning: ModDlcWarning? = null): NativeModStore.InstalledMod {
    return NativeModStore.InstalledMod(
        Paths.get("preview", name),
        mapOf("Name" to name, "Author" to "Example author", "Version" to "1.0"),
        loadPosition,
        warning,
    )
}
