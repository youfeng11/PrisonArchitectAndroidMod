package com.paradoxplaza.prisonarchitect.patools

import android.content.Context
import dagger.Module
import dagger.Binds
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton
import com.paradoxplaza.prisonarchitect.patools.workshop.SteamWorkshopRepository
import com.paradoxplaza.prisonarchitect.patools.workshop.WorkshopRepository

@Module
@InstallIn(SingletonComponent::class)
internal abstract class ModStorageModule {
    @Binds
    abstract fun mods(repository: FileModRepository): ModRepository

    @Binds
    abstract fun workshop(repository: SteamWorkshopRepository): WorkshopRepository

    companion object {
        @Provides
        @Singleton
        fun store(@ApplicationContext context: Context, diagnostics: ModImportDiagnostics): NativeModStore =
            NativeModStore(context.filesDir.toPath(), diagnostics::stage)
    }
}
