package io.github.lsk0522.gyeol.library

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

// Android 8.1 is the newest version that uses the older way of opening photos. Real drawing does not go back to 7.
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [27, 36])
class PhotoLoaderTest : PhotoLoaderChecks()
