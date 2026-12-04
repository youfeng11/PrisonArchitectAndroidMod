package com.paradoxplaza.prisonarchitect.patools

import android.content.res.Configuration
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsConfiguration
import androidx.compose.ui.semantics.SemanticsPropertyReceiver
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.paradoxplaza.prisonarchitect.patools.workshop.*
import java.nio.file.Paths

private val sampleMods = listOf(
    sampleMod("Garden Furniture", 1, ModDlcWarning(listOf("Going Green"), emptyList())),
    sampleMod("Additional Guard Uniforms", 0),
    sampleMod("Clearer Signs", -1),
)
private val previewActions = NativeModsActions(
    openRepository = {}, workshop = WorkshopActions(show = {}, search = {}, sort = {}, period = {},
        goToPage = {}, retry = {}, showDetails = { _, _ -> }, download = {}), pickMod = {}, refresh = {},
    enable = { _, _ -> }, move = { _, _ -> }, remove = {}, play = {},
)
private val sampleItems = listOf(
    WorkshopItem("101", "Office Chair", "A choice of furniture for your prison.", null, 12460),
    WorkshopItem("102", "Additional Guard Uniforms", "Uniform variants for your guards.", null, 9832),
    WorkshopItem("103", "Garden Furniture", "Furniture for outdoor spaces.", null, 2405),
    WorkshopItem("104", "Clearer Needs Icons", "Readable status icons.", null, 1624),
    WorkshopItem("105", "Workshop Decorations", "More objects for workshops.", null, 896),
    WorkshopItem("106", "Library Furniture", "Build a comfortable library.", null, 642),
)

@Preview(name = "Installed phone", widthDp = 390, heightDp = 780, locale = "zh")
@Preview(name = "Installed narrow large text", widthDp = 320, heightDp = 760, fontScale = 1.3f)
@Preview(name = "Installed dark", widthDp = 390, heightDp = 780, locale = "zh", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "Installed tablet", widthDp = 1024, heightDp = 720)
@Composable
private fun InstalledModsPreview() {
    NativeModsPreview(NativeModsUiState(loaded = true, mods = sampleMods, needsRestart = true))
}

@Preview(name = "Empty mods", widthDp = 390, heightDp = 780)
@Composable
private fun EmptyModListPreview() = NativeModsPreview(NativeModsUiState(loaded = true))

@Preview(name = "Initial loading", widthDp = 390, heightDp = 780)
@Composable
private fun LoadingModsPreview() = NativeModsPreview(NativeModsUiState(busy = true))

@Preview(name = "Install confirmation", widthDp = 390, heightDp = 780, locale = "zh")
@Composable
private fun ReplaceInstalledModPreview() {
    val mod = sampleMods.first()
    NativeModsPreview(NativeModsUiState(loaded = true, mods = sampleMods,
        review = InstallReview(mod.name, mod.dlcWarning, replacesExisting = true))) {
        ModInstallDialog(mod.name, mod.dlcWarning, replacing = true, onConfirm = {}, onDismiss = {})
    }
}

@Preview(name = "Mod details", widthDp = 390, heightDp = 780, locale = "zh")
@Composable
private fun InstalledModDetailsPreview() {
    NativeModsPreview(NativeModsUiState(loaded = true, mods = sampleMods)) { ModDetailsDialog(sampleMods.first(), {}) }
}

@Preview(name = "Operation error", widthDp = 390, heightDp = 780, locale = "zh")
@Composable
private fun OperationErrorPreview() {
    NativeModsPreview(NativeModsUiState(loaded = true, mods = sampleMods)) {
        ModErrorDialog(stringResource(R.string.mods_workshop_details_error),
            "Network connection unavailable.", {}, {})
    }
}

@Preview(name = "Workshop phone", widthDp = 390, heightDp = 780, locale = "zh")
@Preview(name = "Workshop narrow", widthDp = 320, heightDp = 760, fontScale = 1.3f)
@Preview(name = "Workshop tablet dark", widthDp = 1024, heightDp = 720, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun WorkshopBrowserPreview() = WorkshopHomePreview(WorkshopUiState(result = WorkshopListing(sampleItems, 4)))

@Preview(name = "Workshop error", widthDp = 390, heightDp = 780)
@Composable
private fun WorkshopErrorPreview() = WorkshopHomePreview(WorkshopUiState(failure = "Network connection unavailable."))

@Preview(name = "Workshop empty", widthDp = 390, heightDp = 780, locale = "zh")
@Composable
private fun WorkshopEmptyPreview() = WorkshopHomePreview(WorkshopUiState(result = WorkshopListing(emptyList(), 1)))

@Preview(name = "Workshop details phone", widthDp = 390, heightDp = 840, locale = "zh")
@Preview(name = "Workshop details tablet", widthDp = 1024, heightDp = 720)
@Preview(name = "Workshop details dark", widthDp = 390, heightDp = 840, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun WorkshopDetailsPreview() {
    NativeModsTheme {
        val packageName = LocalContext.current.packageName
        val screenshots = listOf(R.drawable.ms_extension_24, R.drawable.ms_storefront_24, R.drawable.ms_sports_esports_24)
            .map { "android.resource://$packageName/$it" }
        WorkshopDetails(sampleItems.first(), true, false, {}, {}, WorkshopDetailsUiState(
            detailId = "101", screenshots = screenshots, details = WorkshopItemDetails("Office Chair", "[b]Office furniture[/b]\nChoose comfortable chairs for your offices. This sample shows how a long description is presented in the manager.",
                "12345", 245760, 1764547200, 1764633600, listOf("Objects", "Furniture"), null, 12460),
            requirements = WorkshopRequirements("101", listOf("Going Green"), listOf(RequiredWorkshopMod("102", "Furniture Library")))),
            { _, _ -> }, installed = true, downloading = false)
    }
}

@Composable
private fun WorkshopHomePreview(state: WorkshopUiState) {
    NativeModsTheme {
        NativeModsHome(NativeModsUiState(loaded = true, mods = sampleMods), previewActions, remember { SnackbarHostState() },
            remember { ModReorderState() }, {}, {}, state, setOf("101"), rememberPagerState(initialPage = 1, pageCount = { 2 }), {})
    }
}

@Composable
private fun WorkshopNavigationPreview() {
    val cover = "android.resource://${LocalContext.current.packageName}/${R.drawable.ms_extension_24}"
    val items = remember(cover) { sampleItems.map { it.copy(cover = cover) } }
    NativeModsTheme {
        NativeModsScreen(NativeModsUiState(loaded = true, mods = sampleMods), previewActions,
            remember { SnackbarHostState() }, workshop = WorkshopUiState(result = WorkshopListing(items, 4)),
            workshopDetails = WorkshopDetailsUiState(detailId = items.first().id,
                details = WorkshopItemDetails(items.first().title, items.first().description,
                    "12345", 245760, 1764547200, 1764633600, listOf("Objects", "Furniture"), cover, 12460)))
    }
}

@Composable
private fun NativeModsPreview(state: NativeModsUiState, dialog: @Composable () -> Unit = {}) {
    NativeModsTheme {
        dialog()
        NativeModsScreen(state, previewActions, remember { SnackbarHostState() })
    }
}

private fun sampleMod(name: String, position: Int, warning: ModDlcWarning? = null) = InstalledMod(
    Paths.get("preview", name), mapOf("Name" to name, "Author" to "Community", "Version" to "1.0",
        "Description" to "Add new furniture and visual choices to your prison."), position, warning)

/** Runs the same sample screens as the Studio previews, with no game services or file mutations. */
class DesignPreviewActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (intent.getStringExtra("screen") == "semantics") verifyDetachedSemanticsCallback()
        setContent {
            when (intent.getStringExtra("screen")) {
                "workshop" -> WorkshopBrowserPreview()
                "navigation" -> WorkshopNavigationPreview()
                "details" -> WorkshopDetailsPreview()
                "empty" -> EmptyModListPreview()
                "loading" -> LoadingModsPreview()
                "install" -> ReplaceInstalledModPreview()
                "mod-details" -> InstalledModDetailsPreview()
                "error" -> OperationErrorPreview()
                "workshop-error" -> WorkshopErrorPreview()
                "workshop-empty" -> WorkshopEmptyPreview()
                else -> InstalledModsPreview()
            }
        }
    }
}

/** Exercises the real dependency class; an unpatched Material 3 1.5.0 throws here. */
private fun verifyDetachedSemanticsCallback() {
    var applied = false
    val properties: SemanticsPropertyReceiver.() -> Unit = { applied = true }
    val type = Class.forName("androidx.compose.material3.internal.ChildSemanticsNode")
    val node = type.declaredConstructors.single { it.parameterCount == 1 }.newInstance(properties)
    check(!(node as Modifier.Node).isAttached)
    type.getMethod("applySemantics", SemanticsPropertyReceiver::class.java).invoke(node, SemanticsConfiguration())
    check(!applied) { "Detached node must not publish semantics" }
    Log.i("PASemanticsRegression", "PASS: detached Material 3 semantics callback ignored")
}
