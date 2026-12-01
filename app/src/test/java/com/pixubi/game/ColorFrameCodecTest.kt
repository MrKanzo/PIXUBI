package com.pixubi.game

import org.junit.Assert.*
import org.junit.Test

class ColorFrameCodecTest {
    @Test fun transparentAndRedPixels() {
        val pixels=IntArray(ColorFrameCodec.WIDTH*ColorFrameCodec.HEIGHT)
        pixels[1]=0xffff0000.toInt()
        val frame=ColorFrameCodec.pack(pixels)
        assertEquals(3072,frame.size)
        assertEquals(0xf8,frame[2].toInt() and 255)
        assertEquals(0,frame[3].toInt() and 255)
        assertEquals(1,frame[32].toInt() and 255)
        assertEquals(0,frame[33].toInt() and 255)
    }
    @Test fun distinctColorsAndTransparentBlack() {
        val pixels=IntArray(ColorFrameCodec.WIDTH*ColorFrameCodec.HEIGHT)
        pixels[0]=0xff000000.toInt()
        pixels[1]=0xff00ff00.toInt()
        val frame=ColorFrameCodec.pack(pixels)
        val first=(frame[32].toInt() and 255) ushr 4
        val second=frame[32].toInt() and 15
        assertTrue(first>0 && second>0 && first!=second)
        assertEquals(0,frame[33].toInt() and 255)
    }
}
