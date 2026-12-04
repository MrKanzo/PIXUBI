package com.pixubi.game

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** Capture ONLY the real RobotPreview layer, not the habitat, UI or other apps. */
@Composable internal fun oledRobotMirror(bridge:Esp32Bridge?,position:Float):Modifier{
    if(bridge==null||!bridge.enabled||!bridge.status.startsWith("Підключено")||!bridge.framesSupported||bridge.sdHqActive)return Modifier
    val layer=rememberGraphicsLayer()
    val latestPosition by rememberUpdatedState(position)
    val color=bridge.colorFramesSupported
    val geometry=bridge.geometrySupported
    LaunchedEffect(layer,bridge,color,geometry){
        while(true){
            if(layer.size!=IntSize.Zero){
                try{
                    val image=layer.toImageBitmap().asAndroidBitmap()
                    val x=latestPosition
                    val bytes=withContext(Dispatchers.Default){if(color)ColorFrameCodec.fromBitmap(image,x,geometry) else OledFrameCodec.fromBitmap(image,x)}
                    bridge.updateFrame(bytes)
                }catch(e:CancellationException){throw e}catch(_:Exception){bridge.clearFrame()}
            }
            delay(180)
        }
    }
    DisposableEffect(bridge){onDispose{bridge.clearFrame()}}
    return Modifier.drawWithContent{
        layer.record{this@drawWithContent.drawContent()}
        drawLayer(layer)
    }
}

internal object OledFrameCodec{
    const val WIDTH=128
    const val HEIGHT=48
    const val SIZE=WIDTH*HEIGHT/8
    private val bayer=intArrayOf(0,8,2,10,12,4,14,6,3,11,1,9,15,7,13,5)
    fun fromBitmap(source:Bitmap,position:Float):ByteArray{
        val target=Bitmap.createBitmap(WIDTH,HEIGHT,Bitmap.Config.ARGB_8888)
        val software=if(source.config==Bitmap.Config.HARDWARE)source.copy(Bitmap.Config.ARGB_8888,false) else source
        try{
            val src=software?:return ByteArray(SIZE)
            val scale=minOf(112f/src.width,54f/src.height)
            val w=(src.width*scale).roundToInt().coerceAtLeast(1)
            val h=(src.height*scale).roundToInt().coerceAtLeast(1)
            val x=(WIDTH/2f+(position-.5f)*64f-w/2f).roundToInt()
            val y=(HEIGHT-h)/2
            Canvas(target).drawBitmap(src,null,Rect(x,y,x+w,y+h),Paint(Paint.FILTER_BITMAP_FLAG))
            val pixels=IntArray(WIDTH*HEIGHT)
            target.getPixels(pixels,0,WIDTH,0,0,WIDTH,HEIGHT)
            return pack(pixels)
        }finally{
            if(software!=null&&software!==source)software.recycle()
            target.recycle()
        }
    }
    fun pack(pixels:IntArray):ByteArray{
        require(pixels.size==WIDTH*HEIGHT)
        val result=ByteArray(SIZE)
        fun alpha(x:Int,y:Int)=if(x in 0 until WIDTH&&y in 0 until HEIGHT)pixels[y*WIDTH+x] ushr 24 else 0
        fun lum(c:Int)=(((c ushr 16 and 255)*54+(c ushr 8 and 255)*183+(c and 255)*19) ushr 8)
        for(y in 0 until HEIGHT)for(x in 0 until WIDTH){
            val c=pixels[y*WIDTH+x]
            if(c ushr 24<88)continue
            val l=lum(c)
            val edge=alpha(x-1,y)<88||alpha(x+1,y)<88||alpha(x,y-1)<88||alpha(x,y+1)<88
            val threshold=42+bayer[(y%4)*4+x%4]*11
            if(edge||l>=threshold){
                val index=y*(WIDTH/8)+x/8
                result[index]=(result[index].toInt() or (128 ushr (x%8))).toByte()
            }
        }
        return result
    }
    fun hex(data:ByteArray,from:Int=0,to:Int=data.size):String=buildString((to-from)*2){
        val digits="0123456789ABCDEF"
        for(i in from until to){val n=data[i].toInt() and 255;append(digits[n ushr 4]);append(digits[n and 15])}
    }
}

/** 80x72 transparent indexed sprite, 15 RGB565 colors, 16 fixed chunks. */
internal object ColorFrameCodec {
    const val WIDTH=80
    const val HEIGHT=72
    const val SIZE=3072
    const val SCENE_WIDTH=88
    const val SCENE_HEIGHT=66
    const val SCENE=1
    const val SPRITE=2
    private fun bucket(c:Int)=((c ushr 20 and 15) shl 8) or ((c ushr 12 and 15) shl 4) or (c ushr 4 and 15)
    private fun rgb565(c:Int):Int {
        val r=(c ushr 8 and 15)*17
        val g=(c ushr 4 and 15)*17
        val b=(c and 15)*17
        return ((r ushr 3) shl 11) or ((g ushr 2) shl 5) or (b ushr 3)
    }
    fun fromBitmap(source:Bitmap,position:Float,geometry:Boolean=false):ByteArray {
        val target=Bitmap.createBitmap(WIDTH,HEIGHT,Bitmap.Config.ARGB_8888)
        val software=if(source.config==Bitmap.Config.HARDWARE)source.copy(Bitmap.Config.ARGB_8888,false) else source
        try {
            val src=software?:return ByteArray(SIZE)
            val scale=minOf(64f/src.width,68f/src.height)
            val w=(src.width*scale).roundToInt().coerceAtLeast(1)
            val h=(src.height*scale).roundToInt().coerceAtLeast(1)
            val x=(WIDTH/2f+(position.coerceIn(0f,1f)-.5f)*14f-w/2f).roundToInt()
            val y=(HEIGHT-h)/2
            Canvas(target).drawBitmap(src,null,Rect(x,y,x+w,y+h),Paint(Paint.FILTER_BITMAP_FLAG))
            val pixels=IntArray(WIDTH*HEIGHT)
            target.getPixels(pixels,0,WIDTH,0,0,WIDTH,HEIGHT)
            return pack(pixels,kind=if(geometry)SPRITE else 0)
        }finally {
            if(software!=null&&software!==source)software.recycle()
            target.recycle()
        }
    }
    fun pack(pixels:IntArray,kind:Int=0):ByteArray {
        require(pixels.size==if(kind==SCENE)SCENE_WIDTH*SCENE_HEIGHT else WIDTH*HEIGHT)
        val out=ByteArray(SIZE)
        val histogram=IntArray(4096)
        for(c in pixels)if(c ushr 24>=88)histogram[bucket(c)]++
        val palette=histogram.indices.filter{histogram[it]>0}.sortedByDescending{histogram[it]}.take(15)
        val lookup=IntArray(4096)
        for((i,c) in palette.withIndex()){
            val rgb=rgb565(c)
            out[2*(i+1)]=(rgb ushr 8).toByte()
            out[2*(i+1)+1]=rgb.toByte()
        }
        for(c in histogram.indices)if(histogram[c]>0){
            var best=Int.MAX_VALUE
            for((i,p) in palette.withIndex()){
                val dr=(c ushr 8 and 15)-(p ushr 8 and 15)
                val dg=(c ushr 4 and 15)-(p ushr 4 and 15)
                val db=(c and 15)-(p and 15)
                val d=dr*dr*2+dg*dg*3+db*db
                if(d<best){best=d;lookup[c]=i+1}
            }
        }
        for(i in pixels.indices)if(pixels[i] ushr 24>=88){
            val index=lookup[bucket(pixels[i])]
            val shift=if(i%2==0)4 else 0
            val dest=32+i/2
            out[dest]=(out[dest].toInt() or (index shl shift)).toByte()
        }
        if(kind!=0){out[SIZE-4]=0x50;out[SIZE-3]=0x58;out[SIZE-2]=0x47;out[SIZE-1]=kind.toByte()}
        return out
    }
}
