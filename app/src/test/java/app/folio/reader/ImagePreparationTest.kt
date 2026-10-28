package app.folio.reader

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import app.folio.reader.ui.ImagePageEdits
import app.folio.reader.ui.imagePixelCrop
import app.folio.reader.ui.prepareImagePage
import app.folio.reader.ui.imageOnWhitePaper
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.ByteArrayOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
class ImagePreparationTest {
    @Test fun cropsNormalizedMarginsInDisplayedOrientation() {
        val crop=imagePixelCrop(1000,2000,ImagePageEdits(left=.1f,top=.2f,right=.15f,bottom=.1f))
        assertEquals(100,crop.left); assertEquals(400,crop.top)
        assertEquals(750,crop.width); assertEquals(1400,crop.height)
    }
    @Test fun rejectsExcessiveOrInvalidCrop() {
        listOf(ImagePageEdits(left=.4f,right=.4f),ImagePageEdits(top=-.1f),ImagePageEdits(bottom=Float.NaN)).forEach { edit ->
            assertThrows(IllegalArgumentException::class.java) { imagePixelCrop(100,100,edit) }
        }
    }
    @Test fun tinyImagesKeepAtLeastOnePixel() {
        val crop=imagePixelCrop(1,1,ImagePageEdits(left=.3f,top=.3f,right=.3f,bottom=.3f))
        assertEquals(1,crop.width); assertEquals(1,crop.height)
    }
    // SDK 35 native graphics is not supported by Robolectric's Windows runtime.
    // Run the same API-28+ decoder pipeline with its supported SDK 34 native backend.
    @Test
    @Config(sdk=[34])
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun rotationAndCropProduceNewImageWithoutChangingSource() {
        val context=ApplicationProvider.getApplicationContext<Context>()
        val file=File.createTempFile("folio-test-",".png",context.cacheDir)
        try {
            val original=Bitmap.createBitmap(200,100,Bitmap.Config.ARGB_8888)
            original.eraseColor(Color.RED)
            file.outputStream().use { original.compress(Bitmap.CompressFormat.PNG,100,it) }; original.recycle()
            val before=file.readBytes()
            val transformed=prepareImagePage(context,Uri.fromFile(file),ImagePageEdits(rotation=90,top=.1f,bottom=.1f))
            try { assertEquals(100,transformed.width); assertEquals(160,transformed.height) } finally { transformed.recycle() }
            assertArrayEquals(before,file.readBytes())
        } finally { file.delete() }
    }
    @Test
    @Config(sdk=[34])
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun transparentImageIsCompositedOntoWhiteBeforeJpegEncoding() {
        val source=Bitmap.createBitmap(32,32,Bitmap.Config.ARGB_8888)
        source.eraseColor(Color.TRANSPARENT)
        source.setPixel(16,16,Color.argb(128,255,0,0))
        val flattened=imageOnWhitePaper(source)
        try {
            assertEquals(Color.WHITE,flattened.getPixel(0,0))
            assertFalse(flattened.hasAlpha())
            val blended=flattened.getPixel(16,16)
            assertEquals(255,Color.red(blended))
            assertTrue(Color.green(blended) in 126..128)
            assertTrue(Color.blue(blended) in 126..128)
            assertEquals(Color.TRANSPARENT,source.getPixel(0,0))
            val output=ByteArrayOutputStream()
            assertTrue(flattened.compress(Bitmap.CompressFormat.JPEG,96,output))
            val jpeg=BitmapFactory.decodeByteArray(output.toByteArray(),0,output.size())
            try {
                val corner=jpeg.getPixel(0,0)
                assertTrue(Color.red(corner)>245 && Color.green(corner)>245 && Color.blue(corner)>245)
            } finally { jpeg.recycle() }
        } finally { flattened.recycle(); source.recycle() }
    }
}
