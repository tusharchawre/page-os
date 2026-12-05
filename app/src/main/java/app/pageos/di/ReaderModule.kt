package app.pageos.di

import app.pageos.reader.ReaderEngine
import app.pageos.reader.readium.ReadiumReaderEngine
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import org.readium.r2.shared.util.asset.AssetRetriever
import org.readium.r2.streamer.PublicationOpener

@Module
@InstallIn(SingletonComponent::class)
object ReaderModule {
    /** Unscoped: each create() is a fresh engine, owned by one reader ViewModel. */
    @Provides
    fun readerEngineFactory(assetRetriever: AssetRetriever, publicationOpener: PublicationOpener): ReaderEngine.Factory =
        ReaderEngine.Factory { ReadiumReaderEngine(assetRetriever, publicationOpener) }
}
