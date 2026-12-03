package com.paradoxplaza.prisonarchitect.patools

import androidx.annotation.StringRes

internal class ModNotice(@StringRes val resource: Int, vararg arguments: String) {
    val args = arguments
}
internal class ModOperationError(val notice: ModNotice, val details: String, val workshopId: String? = null)
internal data class InstallReview(val name: String, val dlcWarning: ModDlcWarning?, val replacesExisting: Boolean, val requirements: WorkshopRequirements? = null)

internal data class NativeModsUiState(
    val mods: List<NativeModStore.InstalledMod> = emptyList(),
    val loaded: Boolean = false,
    val busy: Boolean = false,
    val refreshing: Boolean = false,
    val pickingArchive: Boolean = false,
    val needsRestart: Boolean = false,
    val confirmRestart: Boolean = false,
    val thumbnailRevision: Int = 0,
    val installRevision: Int = 0,
    val homeRequest: Long = 0,
    val downloading: String? = null,
    val review: InstallReview? = null,
    val message: ModNotice? = null,
    val operationError: ModOperationError? = null,
) {
    val importPending get() = review != null
    val canRefresh get() = !busy && !pickingArchive && !importPending
    val canEdit get() = loaded && canRefresh
    val canPlay get() = canRefresh
    val showProgress get() = busy && !refreshing
}

internal class NativeModsActions(
    val pickMod: () -> Unit,
    val refresh: () -> Unit,
    val enable: (NativeModStore.InstalledMod, Boolean) -> Unit,
    val move: (NativeModStore.InstalledMod, Int) -> Unit,
    val remove: (NativeModStore.InstalledMod) -> Unit,
    val play: () -> Unit,
    val openRepository: () -> Unit,
    val downloadWorkshop: (String) -> Unit,
    val showWorkshop: (String) -> Unit,
    val searchWorkshop: (String) -> Unit,
    val sortWorkshop: (String) -> Unit,
    val pageWorkshop: (Int) -> Unit,
    val retryListing: () -> Unit,
    val showWorkshopDetails: (String, Boolean) -> Unit,
)
