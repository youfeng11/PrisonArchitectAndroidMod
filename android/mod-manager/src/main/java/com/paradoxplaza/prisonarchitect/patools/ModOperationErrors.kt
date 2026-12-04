package com.paradoxplaza.prisonarchitect.patools

import android.util.Log
import com.paradoxplaza.prisonarchitect.patools.workshop.SteamWorkshop
import java.io.FileNotFoundException
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

/** Converts operation failures to presentation data without owning screen state. */
internal class ModOperationErrors @Inject constructor(
    private val diagnostics: ModImportDiagnostics,
    @param:IoDispatcher private val io: CoroutineDispatcher,
) {
    suspend fun previousFailure(): ModOperationError? = withContext(io) {
        diagnostics.previousFailure()?.let { ModOperationError(ModNotice(it.reason), it.details) }
    }

    fun report(failure: Throwable, workshopId: String? = null): ModOperationError {
        Log.e("PAToolsMods", "Mod operation failed", failure)
        val error = ModOperationError(notice(failure), diagnostics.describe(failure),
            workshopId.takeIf { failure is SteamWorkshop.ConnectionFailure })
        diagnostics.complete()
        return error
    }

    companion object {
        fun notice(failure: Throwable): ModNotice = when (failure) {
            is NativeModStore.InvalidModException -> ModNotice(invalidModResource(failure.reason), *failure.arguments)
            is SteamWorkshop.Unavailable -> ModNotice(R.string.mods_workshop_unavailable)
            is SteamWorkshop.ConnectionFailure -> ModNotice(when (failure.stage) {
                SteamWorkshop.Stage.DETAILS -> R.string.mods_workshop_details_error
                SteamWorkshop.Stage.FILE -> R.string.mods_workshop_file_error
            })
            is FileNotFoundException -> ModNotice(R.string.mods_import_unreadable)
            is SecurityException -> ModNotice(R.string.mods_access_error)
            else -> ModNotice(R.string.mods_io_error)
        }

        private fun invalidModResource(reason: NativeModStore.ModError): Int = when (reason) {
            NativeModStore.ModError.NAME_MISMATCH -> R.string.mods_error_name_mismatch
            NativeModStore.ModError.AMBIGUOUS_NAME -> R.string.mods_error_ambiguous_name
            NativeModStore.ModError.MISSING_UPDATE -> R.string.mods_error_missing_update
            NativeModStore.ModError.CHANGED_UPDATE -> R.string.mods_error_changed_update
            NativeModStore.ModError.DUPLICATE_PATH_OR_SIZE -> R.string.mods_error_duplicate_path_or_size
            NativeModStore.ModError.CORRUPT_ENTRY -> R.string.mods_error_corrupt_entry
            NativeModStore.ModError.MISSING_MANIFEST -> R.string.mods_error_missing_manifest
            NativeModStore.ModError.TOO_MANY_ENTRIES -> R.string.mods_error_too_many_entries
            NativeModStore.ModError.INVALID_PATH -> R.string.mods_error_invalid_path
            NativeModStore.ModError.MULTIPLE_MODS -> R.string.mods_error_multiple_mods
            NativeModStore.ModError.INVALID_NAME -> R.string.mods_error_invalid_name
            NativeModStore.ModError.LONG_SELECTION -> R.string.mods_error_long_selection
            NativeModStore.ModError.TEXT_SIZE -> R.string.mods_error_text_size
            NativeModStore.ModError.TEXT_ENCODING -> R.string.mods_error_text_encoding
            NativeModStore.ModError.ARCHIVE_SIZE -> R.string.mods_error_archive_size
            NativeModStore.ModError.ENCRYPTED_ARCHIVE -> R.string.mods_error_encrypted_archive
            NativeModStore.ModError.UNSUPPORTED_FORMAT -> R.string.mods_error_archive_format
            NativeModStore.ModError.UNSUPPORTED_ENTRY -> R.string.mods_error_archive_entry
            NativeModStore.ModError.ARCHIVE_UNAVAILABLE -> R.string.mods_error_archive_unavailable
        }
    }
}
