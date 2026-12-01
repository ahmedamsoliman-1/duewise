package com.duewise.app

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class DuewiseApp : Application(), ImageLoaderFactory {
    @Inject lateinit var imageLoader: ImageLoader
    override fun newImageLoader(): ImageLoader = imageLoader
}
