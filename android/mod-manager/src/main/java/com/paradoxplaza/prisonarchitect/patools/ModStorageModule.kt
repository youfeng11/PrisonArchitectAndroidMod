package com.paradoxplaza.prisonarchitect.patools

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
internal object ModStorageModule {
    @Provides
    @Singleton
    fun store(@ApplicationContext context: Context, diagnostics: ModImportDiagnostics): NativeModStore =
        NativeModStore(context.filesDir.toPath(), diagnostics::stage)
}
