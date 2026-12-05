package app.pageos.di

import android.content.Context
import app.pageos.data.importer.BookImporter
import app.pageos.data.importer.ReadiumBookImporter
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import org.readium.r2.shared.util.asset.AssetRetriever
import org.readium.r2.shared.util.http.DefaultHttpClient
import org.readium.r2.shared.util.http.HttpClient
import org.readium.r2.streamer.PublicationOpener
import org.readium.r2.streamer.parser.DefaultPublicationParser
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class ImportModule {
    @Binds
    @Singleton
    abstract fun bookImporter(impl: ReadiumBookImporter): BookImporter

    companion object {
        // Readium's parsers require an HttpClient even though we only open local files.
        @Provides
        @Singleton
        fun httpClient(): HttpClient = DefaultHttpClient()

        @Provides
        @Singleton
        fun assetRetriever(@ApplicationContext context: Context, httpClient: HttpClient): AssetRetriever =
            AssetRetriever(context.contentResolver, httpClient)

        @Provides
        @Singleton
        fun publicationOpener(
            @ApplicationContext context: Context,
            httpClient: HttpClient,
            assetRetriever: AssetRetriever,
        ): PublicationOpener = PublicationOpener(
            DefaultPublicationParser(context, httpClient, assetRetriever, pdfFactory = null),
        )
    }
}
