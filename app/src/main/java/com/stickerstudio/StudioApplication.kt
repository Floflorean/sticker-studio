package com.stickerstudio

import android.app.Application
import android.os.Build
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.ImageDecoderDecoder
import dalvik.system.ZipPathValidator

class StudioApplication : Application(), ImageLoaderFactory {
    override fun onCreate() {
        super.onCreate()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            // Third-party .wastickers archives often contain leading '/' entry paths;
            // WastickersArchive performs its own canonical-path and '..' validation.
            ZipPathValidator.clearCallback()
        }
    }

    override fun newImageLoader() =
        ImageLoader.Builder(this).components { add(ImageDecoderDecoder.Factory()) }.build()
}
