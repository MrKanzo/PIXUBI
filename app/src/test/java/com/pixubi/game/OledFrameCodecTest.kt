package com.pixubi.game
import org.junit.Assert.*
import org.junit.Test
class OledFrameCodecTest{
    @Test fun bitOrderAndSize(){
        val pixels=IntArray(128*48)
        pixels[0]=-1;pixels[7]=-1;pixels[8]=-1;pixels[128*48-1]=-1
        val bytes=OledFrameCodec.pack(pixels)
        assertEquals(768,bytes.size)
        assertEquals(0x81,bytes[0].toInt() and 255)
        assertEquals(0x80,bytes[1].toInt() and 255)
        assertEquals(1,bytes.last().toInt() and 255)
        assertEquals("8180",OledFrameCodec.hex(bytes,0,2))
    }
    @Test fun transparentBackground(){assertTrue(OledFrameCodec.pack(IntArray(128*48)).all{it==0.toByte()})}
}
