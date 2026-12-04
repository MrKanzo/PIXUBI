package com.pixubi.game

import android.graphics.Canvas as NativeCanvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

// Coordinates and RGB565 colors follow the native ST7789 Twin firmware.
private class TwinPainter(private val c:NativeCanvas){
    private val p=Paint().apply{isAntiAlias=false;typeface=Typeface.MONOSPACE}
    private val colors=intArrayOf(0x0843,0x1128,0x19AB,0xFFFF,0xA65A,0x07FF,0x47EA,0xFFE0,0xFA68,0xC39F,0x8412,0,0x10A6,0x32AC,0x2129,0x4B2E,0,0,0,0xF7BF,0x0843,0x29AA,0xFBAE,0x7DFF,0xBDF7,0xE73C,0x5B9F,0xA2EA,0x4E69,0xFBE0,0xC59F,0x632C)
    private fun rgb(v:Int):Int=android.graphics.Color.rgb(((v shr 11)and 31)*255/31,((v shr 5)and 63)*255/63,(v and 31)*255/31)
    private fun ink(i:Int){p.color=rgb(colors[i]);p.style=Paint.Style.FILL}
    fun rr(x:Int,y:Int,w:Int,h:Int,r:Int,i:Int){if(w<=0||h<=0)return;ink(i);c.drawRoundRect(x.toFloat(),y.toFloat(),(x+w).toFloat(),(y+h).toFloat(),r.toFloat(),r.toFloat(),p)}
    fun rect(x:Int,y:Int,w:Int,h:Int,i:Int)=rr(x,y,w,h,0,i)
    fun line(x:Int,y:Int,u:Int,v:Int,i:Int){ink(i);p.strokeWidth=1f;c.drawLine(x.toFloat(),y.toFloat(),u.toFloat(),v.toFloat(),p)}
    fun circle(x:Int,y:Int,r:Int,i:Int,fill:Boolean=true){ink(i);if(!fill){p.style=Paint.Style.STROKE;p.strokeWidth=1f};c.drawCircle(x.toFloat(),y.toFloat(),r.toFloat(),p)}
    fun arc(x:Int,y:Int,r:Int,top:Boolean,i:Int){ink(i);p.style=Paint.Style.STROKE;p.strokeWidth=2f;c.drawArc(RectF((x-r).toFloat(),(y-r).toFloat(),(x+r).toFloat(),(y+r).toFloat()),if(top)180f else 0f,180f,false,p)}
    fun tri(x:Int,y:Int,u:Int,v:Int,a:Int,b:Int,i:Int){ink(i);val q=Path().apply{moveTo(x.toFloat(),y.toFloat());lineTo(u.toFloat(),v.toFloat());lineTo(a.toFloat(),b.toFloat());close()};c.drawPath(q,p)}
    fun text(x:Int,y:Int,t:String,i:Int=3){ink(i);p.textSize=8f;c.drawText(t,x.toFloat(),(y+7).toFloat(),p)}
    fun room(s:RobotSeries,night:Boolean=false){
        val bg=when(s){
            RobotSeries.KAGE->intArrayOf(0x10A8,0x31A9,0x2128,0x7049)
            RobotSeries.COMPANION,RobotSeries.MYCELIA->intArrayOf(0x11A7,0x3BAA,0x2289,0x54EC)
            RobotSeries.GLITCH->intArrayOf(0x20A8,0x41AA,0x2929,0x798D)
            RobotSeries.VALKYRIE->intArrayOf(0x21CA,0x6C51,0x39CA,0xB5AD)
            RobotSeries.NEXUS->intArrayOf(0x0847,0x1ACE,0x112A,0x23F3)
            RobotSeries.SYMBIONT->intArrayOf(0x1083,0x3989,0x2146,0x5368)
            else->intArrayOf(0x10A6,0x32AC,0x2129,0x4B2E)
        }
        if(night)for(i in 0..2)bg[i]=(bg[i] shr 1) and 0x7BEF
        bg.copyInto(colors,12)
        rect(0,0,240,240,0);rect(0,20,240,112,12);rect(0,132,240,67,13)
        when(s){
            RobotSeries.KAGE->{circle(189,44,20,4);tri(0,144,52,70,108,144,1);tri(125,144,190,76,239,144,1);for(x in listOf(12,204)){rect(x,68,18,78,15);tri(x-10,70,x+9,48,x+28,70,1);rect(x+6,95,6,12,7)}}
            RobotSeries.NEXUS->{for(r in 24..66 step 14)circle(120,85,r,15,false);for(x in 8..239 step 28){line(x,24,x,159,15);rect(x,40+x%70,4,8,5)}}
            RobotSeries.MYCELIA,RobotSeries.COMPANION,RobotSeries.SYMBIONT->{for(i in 0..7){val x=if(i<4)4+i*12 else 192+(i-4)*12;val y=64+i*13%55;line(x,171,x+3,y,15);circle(x+3,y,7,15);circle(x+3,y,2,if(s==RobotSeries.COMPANION)7 else 6)}}
            RobotSeries.VALKYRIE->{for(x in listOf(10,210)){rr(x,44,21,111,8,15);line(x+10,54,x+10,150,7)};circle(120,84,61,15,false)}
            RobotSeries.GLITCH->{for(i in 0..8){val x=i*27;val y=40+i*19%61;rect(x,y,23,152-y,1);for(j in y+9..144 step 13)line(x+4,j,x+15,j,15)}}
            else->{for(x in 12..239 step 53){rect(x,22,5,139,15);line(x+6,24,x+6,154,2)};rect(72,43,96,88,15);rect(74,45,92,84,12);for(i in 0..3)line(80,56+i*17,160,56+i*17,2);for(x in listOf(6,210)){rr(x,100,29,56,4,1);for(j in 0..2)line(x+5,110+j*12,x+23,110+j*12,5)}}
        }
        rect(0,159,240,40,14);line(0,159,239,159,15)
        for(i in -3..3)line(120+i*19,159,120+i*48,198,2)
        for(y in 168..198 step 10)line(0,y,239,y,2)
        rect(0,0,240,20,1);line(0,19,239,19,15);rect(0,199,240,41,1);line(0,199,239,199,15);line(79,215,79,236,2);line(159,215,159,236,2)
    }
    fun robot(s:RobotSeries,rank:Int,action:RobotAction,face:RobotFace,view:RobotView,x:Int,ms:Long,accent:Int,gear:Int,outfit:List<Int>,vib:Int,cold:Boolean,camp:String="",frost:Boolean=false,hot:Boolean=false){
        val pal=arrayOf(intArrayOf(0x38D1,0x85BC,0x07FF),intArrayOf(0xB2B0,0xF55B,0xFD1B),intArrayOf(0x318B,0x7358,0xA6FF),intArrayOf(0x4910,0xA2B9,0xFA68),intArrayOf(0x8C65,0xE6CB,0xFFE0),intArrayOf(0x2354,0x4E1F,0x07FF),intArrayOf(0x2AC5,0x77A8,0xBFE0),intArrayOf(0x3BCB,0xA6D2,0x7FF6))
        pal[s.ordinal].copyInto(colors,16);colors[18]=accent
        val a=action.name
        val animal=s==RobotSeries.SYMBIONT||s==RobotSeries.MYCELIA
        val walking=a in listOf("WALK","RUN","NINJA_DASH")
        val tick=(ms/100%12).toInt();val wave=if(tick<6)tick else 12-tick
        val lift=if(a=="JUMP")wave*4 else if(a=="HOVER"||a=="BIO_FLIGHT")12+wave else 0
        val sitting=camp=="CAMP_LIGHT"||camp=="CAMP_WARM"
        val y=92-lift+(if(a=="SLEEP")4 else if(walking)wave/2 else 0)+(if(sitting)18 else 0)
        val step=if(walking)if(tick<6)5 else -5 else 0
        val w=(if(s==RobotSeries.KAGE)43 else if(animal)45 else 49)+rank*2
        c.save();c.clipRect(0,20,240,199)
        rr(x-49,184,98,8,4,2)
        c.translate((if(vib==1)if(ms/80%2==0L)-6 else 6 else if(cold)if(ms/110%2==0L)-2 else 2 else 0).toFloat(),0f)
        if(view!=RobotView.FRONT){side(s,rank,a,face,view,x,y,step,wave,ms,gear,outfit);c.restore();return}
        if(rank>=3||s==RobotSeries.VALKYRIE||a=="BIO_FLIGHT")for(e in listOf(-1,1)){tri(x+e*23,y+25,x+e*67,y-25,x+e*57,y+53,16);tri(x+e*30,y+23,x+e*62,y-14,x+e*51,y+42,18)}
        if(s==RobotSeries.KAGE){line(x+12,y+66,x+48,y-15,20);line(x+13,y+65,x+47,y-15,16);line(x+42,y-5,x+56,y-35,19)}
        if(animal){
            rr(x-55,y+22,110,44,15,20);rr(x-52,y+24,104,36,12,16)
            for(i in 0..3){val l=x-49+i*27;val d=if(i%2==1)step else -step;rr(l,y+53+d,18,29,5,20);rr(l+3,y+54+d,12,23,4,17)}
            for(i in 0..2){val l=x-30+i*30;if(s==RobotSeries.MYCELIA){circle(l,y+29,13,16);circle(l,y+25,10,17);circle(l,y+22,3,18)}else tri(l-8,y+35,l,y+9,l+8,y+35,18)}
        }else{
            for(e in listOf(-1,1)){val l=x+e*(17+rank*2)
                if(sitting){rr(l-14,y+51,28,18,7,20);rr(l-11,y+53,22,12,5,17);rr(l-16,y+62,31,7,3,16)}
                else{rr(l-12,y+54+e*step,24,32,6,20);rr(l-9,y+55+e*step,18,24,4,17);rr(l-13,y+77+e*step,26,9,3,16);rr(l-8,y+78+e*step,16,3,1,18)}}
            val torso=if(s==RobotSeries.KAGE)23+rank*2 else 31+rank*2;rr(x-torso,y+24,torso*2,43,12,20);rr(x-torso+3,y+25,torso*2-6,36,10,16);rr(x-torso+7,y+27,torso*2-14,16,6,17);circle(x,y+43,12,20);circle(x,y+43,8,18);circle(x-2,y+40,3,19)

        }
        garments(x,y,s,rank,a,step,wave,cold,sitting,0,gear,outfit)
        if(s==RobotSeries.COMPANION)for(e in listOf(-1,1)){rr(x+e*(w-4)-8,y-29,16,65+rank*5,7,16);rr(x+e*(w-4)-5,y-25,10,56+rank*5,5,17)}
        if(s==RobotSeries.KAGE)tri(x-w,y+17,x-w-20,y+50,x-w+12,y+32,18)
        if(s==RobotSeries.NEXUS){circle(x,y-43,12,18,false);circle(x,y-43,11,18,false);circle(x,y-43,4,19)}
        if(s==RobotSeries.GLITCH){rr(x-w-7,y-25,19,13,2,18);rr(x+w-11,y+8,19,13,2,17)}
        if(s==RobotSeries.VALKYRIE)for(e in listOf(-1,1))tri(x+e*(w-8),y-20,x+e*(w+13),y-46,x+e*(w+4),y+2,17)
        rr(x-w,y-34,w*2,67,if(rank>=3)9 else 17,20);rr(x-w+3,y-31,w*2-6,60,if(rank>=3)7 else 14,16);rr(x-w+7,y-28,w*2-14,14,6,17);rr(x-41,y-21,82,49,10,20)
        for(e in listOf(-1,1))rr(x+e*(w-5)-3,y-7,6,19,2,17)
        if(rank>=1)rr(x-12,y-29,24,5,2,18)
        if(rank>=2)rr(x-35,y+29,70,4,2,18)
        if(rank==4){tri(x-13,y-33,x,y-53,x+13,y-33,18);circle(x,y-40,4,19)}
        eyes(x+if(view==RobotView.LEFT)-3 else if(view==RobotView.RIGHT)3 else 0,y-4,ms%3100<130,if(a=="SLEEP")RobotFace.SLEEP else face)
        if(a=="SCAN"||a=="HACK")line(x-46,y-26+wave*9,x+45,y-26+wave*9,18)
        if(a in listOf("CHARGE","ENERGY_SHIELD","BIO_REGENERATE","REASSEMBLE"))circle(x,110,65+wave,18,false)
        if(a in listOf("DRONE_SWARM","HOLO_CLONE","MYCO_BLOOM"))for(e in listOf(-1,1)){circle(x+e*63,y-14+wave*5,6,18);circle(x+e*63,y-14+wave*5,3,19)}
        if(a=="ATTACK"||a=="NINJA_DASH")line(x+30,y+24,x+64,y-18,18)
        if(a=="TELEPORT"||a=="BIO_CAMOUFLAGE")for(i in 0..7)line(x-61+(i%2)*12,y-35+i*14+wave,x-61+(i%2)*12+34+wave*5,y-35+i*14+wave,18)
        if(a=="BIO_GROW")for(e in listOf(-1,1))tri(x+e*39,y+26,x+e*(48+wave),y-16,x+e*58,y+25,18)
        clothes(x,y,w,gear,outfit,0,animal,sitting)
        if(vib==0&&!sitting&&frost&&ms%4500<1200){val t=(ms%4500/150).toInt();for(i in 0..2)circle(x+13+t*3+i*5,y+16-t-i*2,2+i,24,false)}
        if(vib==0&&a=="IDLE"&&hot&&ms%7000<1300)circle(x+w-8,y-15+(ms%7000/150).toInt()*3,3,5)
        c.restore()
    }
    private fun side(s:RobotSeries,rank:Int,a:String,f:RobotFace,view:RobotView,x:Int,y:Int,step:Int,wave:Int,ms:Long,gear:Int,outfit:List<Int>){
        val d=if(view==RobotView.RIGHT)1 else -1
        val animal=s==RobotSeries.SYMBIONT||s==RobotSeries.MYCELIA
        if(s==RobotSeries.KAGE){line(x-d*12,y+66,x-d*29,y-10,20);line(x-d*13,y+65,x-d*29,y-10,16);line(x-d*29,y-10,x-d*38,y-35,19)}
        if(animal){rr(x-44,y+22,88,43,13,16);for(i in 0..3)rr(x-38+i*21,y+53+if(i%2==0)step else -step,15,29,5,17)}
        else{
            for(e in listOf(-1,1)){val l=x+e*(9+step);rr(l-9,y+52,18,34,5,20);rr(l-6,y+54,12,26,4,17);rr(l-9+d*5,y+77,23,9,3,16);rect(l-5+d*5,y+78,14,3,18)}
            rr(x-21,y+23,42,44,9,20);rr(x-18,y+25,36,37,8,16);rr(x-14,y+26,28,13,4,17)

        }
        garments(x,y,s,rank,a,step,wave,false,false,d,gear,outfit)
        if(s==RobotSeries.KAGE)tri(x-d*14,y+18,x-d*(56+wave),y+31,x-d*10,y+35,18)
        if(rank>=3||s==RobotSeries.VALKYRIE)tri(x-d*13,y+25,x-d*60,y-19,x-d*49,y+55,17)
        val hx=x+d*8
        rr(hx-31,y-34,62,67,13,20);rr(hx-28,y-31,56,60,11,16);rr(hx-24,y-28,48,12,5,17)
        rr(hx+d*12-20,y-21,40,49,9,20);circle(hx-d*17,y-1,7,17)
        val ex=hx+d*14
        when{
            a=="SLEEP"||f==RobotFace.SLEEP||ms%3100<130->rr(ex-10,y-5,20,4,2,18)
            f==RobotFace.HAPPY->arc(ex,y+2,10,true,18)
            f==RobotFace.SURPRISE->{circle(ex,y-4,10,18);circle(ex,y-4,4,20)}
            f==RobotFace.ANGRY||f==RobotFace.SAD->{rr(ex-9,y-10,18,17,4,18);val k=if(f==RobotFace.ANGRY)d else -d;tri(ex-12,y-16,ex+12,y-16,ex+k*12,y-3,20)}
            else->{rr(ex-8,y-14,16,21,5,18);rr(ex-5,y-11,5,5,2,19)}
        }
        if(f==RobotFace.SURPRISE)circle(ex,y+15,5,18,false)else if(f==RobotFace.SAD)arc(ex,y+19,7,true,18)else rr(ex-5,y+15,10,3,1,18)
        clothes(hx,y,31,gear,outfit,d,animal)
    }
    private fun clothes(x:Int,y:Int,w:Int,g:Int,o:List<Int>,d:Int,animal:Boolean,sitting:Boolean=false){
        fun item(i:Int)=o.getOrElse(i){0}
        fun col(v:Int)=25+((v-1).coerceAtLeast(0)%6)
        val hat=item(0);val mask=item(1);val extra=item(5)
        if(hat>0||g and 1!=0){val k=if(hat>0)col(hat) else 17
            when(hat){1->{rr(x-w,y-43,w*2,15,5,k);rect(x-6,y-32,w+18,5,k)};2->rr(x-w,y-48,w*2,19,9,k);4->{rect(x-w+7,y-39,w*2-14,10,k);for(e in -1..1)tri(x+e*20-8,y-39,x+e*20,y-54,x+e*20+8,y-39,k)};6->{rr(x-w,y-46,w*2,17,8,k);rr(x-w-8,y-34,w*2+16,6,2,k)};else->{rr(x-w,y-42,w*2,12,4,k);rect(x-w,y-31,5,16,k);rect(x+w-5,y-31,5,16,k)}}
        }
        if(mask>0){val k=col(mask);if(mask==3||mask==4){rr(x-29,y+18,58,8,3,k)}else if(d==0){for(e in listOf(-1,1)){val a=x+e*21;line(a-13,y-16,a+13,y-16,k);line(a-13,y+10,a+13,y+10,k);line(a-13,y-16,a-13,y+10,k);line(a+13,y-16,a+13,y+10,k)};line(x-8,y-4,x+8,y-4,k)}else{line(x+d*14-11,y-16,x+d*14+11,y-16,k);line(x+d*14-11,y+10,x+d*14+11,y+10,k)}}

        if(g and 16!=0)rr(x-35,y+34,9,23,3,17)
        if(extra>0){val k=col(extra);when(extra){1->rr(x-25,y+27,50,7,3,k);2->rr(x-39,y+33,12,26,4,k);3->{circle(x-w,y-8,7,k);circle(x+w,y-8,7,k)};4->{circle(x+56,y-24,8,k);circle(x+56,y-24,3,19)};5->{tri(x-27,y+35,x-60,y+5,x-52,y+55,k);tri(x+27,y+35,x+60,y+5,x+52,y+55,k)};6->{arc(x,y-49,43,true,k);line(x+40,y-49,x+40,y+40,k)}}}
    }

    // Modular cloth layers share the chassis joint coordinates; IDs remain stable.
    private fun fabric(id:Int)=when(id){1->16;2->17;3->27;4->16;5->26;6->21;7->25;8->16;9->24;10->27;11->28;12->21;else->16}

    private fun polygon(i:Int,vararg xy:Int){
        ink(i);val q=Path()
        q.moveTo(xy[0].toFloat(),xy[1].toFloat())
        for(j in 2 until xy.size step 2)q.lineTo(xy[j].toFloat(),xy[j+1].toFloat())
        q.close();c.drawPath(q,p)
    }
    private fun topBody(x:Int,y:Int,w:Int,h:Int,id:Int,d:Int){
        val k=fabric(id);val trim=if(id==2||id==5||id==9)25 else if(id in listOf(6,10,12))5 else 18
        val bulky=id==2||id==6;val a=w+if(bulky)2 else 0
        polygon(20,x-a+5,y,x+a-5,y,x+a+2,y+9,x+a-2,y+h-5,x+a-6,y+h,x-a+6,y+h,x-a+2,y+h-5,x-a-2,y+9)
        polygon(k,x-a+6,y+2,x+a-6,y+2,x+a,y+10,x+a-4,y+h-5,x+a-7,y+h-2,x-a+7,y+h-2,x-a+4,y+h-5,x-a,y+10)
        line(x-a+6,y+4,x-a+3,y+h-7,17)
        rr(x-a+5,y+h-5,a*2-10,4,2,20)
        if(d!=0){
            val front=x+d*(a-5)
            line(front,y+6,front,y+h-6,trim)
            if(id !in 7..10){rr(x-d*5-5,y+h-17,11,9,3,20);rr(x-d*5-4,y+h-16,9,6,2,k)}
            if(id==2)for(j in 12 until h-7 step 7)line(x-a+5,y+j,x+a-5,y+j,20)
            return
        }
        if(id in 7..10){
            arc(x,y+2,8,false,20)
            when(id){
                8->{rr(x-7,y+10,14,12,3,trim);rect(x-4,y+13,3,3,20);rect(x+2,y+13,3,3,20);rect(x-3,y+18,6,2,20)}
                9->for(j in 11 until h-8 step 6){line(x-9,y+j,x+9,y+j,trim);for(e in listOf(-1,1))rect(x+e*6,y+j-2,2,2,trim)}
                10->{line(x-a+5,y+5,x-a+10,y+h-7,trim);line(x+a-5,y+5,x+a-10,y+h-7,trim)}
                else->rr(x-5,y+11,10,8,3,trim)
            }
        }else{
            if(id==2){rr(x-a+4,y+1,a*2-8,7,3,trim);for(j in 12 until h-8 step 8){line(x-a+4,y+j,x-3,y+j,20);line(x+3,y+j,x+a-4,y+j,20)}}
            else{tri(x-a+5,y+2,x-3,y+9,x-8,y+12,trim);tri(x+a-5,y+2,x+3,y+9,x+8,y+12,trim)}
            if(id==1||id==11){rr(x-11,y+h-16,22,9,4,20);rr(x-9,y+h-15,18,6,3,k);line(x-7,y+h-13,x+7,y+h-13,trim)}
            else if(id==4){line(x-a+5,y+5,x+a-5,y+h-7,trim);circle(x,y+10,3,trim)}
            else{
                rect(x-1,y+6,3,h-10,20);rect(x,y+8,1,h-14,trim);rr(x-2,y+8,4,5,1,25)
                for(e in listOf(-1,1)){val px=x+e*(a-11);rr(px-6,y+h-17,12,10,3,20);rr(px-5,y+h-16,10,7,2,k);line(px-4,y+h-14,px+4,y+h-14,trim)}
            }
        }
    }
    private fun sleeve(x:Int,y:Int,w:Int,h:Int,id:Int){
        if(id in listOf(3,4,8))return
        val length=if(id==7||id==10)minOf(h,12) else h
        val k=fabric(id);val a=w/2+if(id==2)2 else 0
        polygon(20,x-a+3,y,x+a-3,y,x+a,y+5,x+a-2,y+length,x-a+2,y+length,x-a,y+5)
        polygon(k,x-a+4,y+2,x+a-4,y+2,x+a-2,y+6,x+a-3,y+length-3,x-a+3,y+length-3,x-a+2,y+6)
        rr(x-a+2,y+length-4,a*2-4,3,1,20)
        if(id==2)for(j in 8 until length-4 step 7)line(x-a+3,y+j,x+a-3,y+j,20)
        if(id in listOf(6,10,12))line(x-a+3,y+5,x-a+3,y+length-5,5)
    }
    // Each arm is one shoulder/elbow/hand assembly. The sleeve uses the same pivot.
    private fun arm(sx:Int,sy:Int,hx:Int,hy:Int,id:Int,armor:Boolean){
        val dx=hx-sx;val dy=hy-sy
        val len=kotlin.math.sqrt((dx*dx+dy*dy).toDouble()).toInt().coerceAtLeast(10)
        c.save();c.translate(sx.toFloat(),sy.toFloat())
        c.rotate((-kotlin.math.atan2(dx.toDouble(),dy.toDouble())*180.0/Math.PI).toFloat())
        rr(-8,-5,16,len+10,6,20);rr(-6,-3,12,len+3,5,17)
        circle(0,0,6,16)
        if(id>0)sleeve(0,-5,16,len+1,id)
        if(armor)rr(-7,len/2,14,9,3,16)
        rr(-7,len-2,14,10,4,20);rr(-5,len,10,6,3,17)
        c.restore()
    }
    private fun trouser(x:Int,y:Int,w:Int,h:Int,id:Int){
        val k=when(id){1->27;2->26;3->21;4->16;5->24;6->21;7->16;8->27;9->26;10->21;else->16}
        val trim=if(id==4)25 else if(id in listOf(6,10))5 else 17
        val a=w/2
        polygon(20,x-a,y,x+a,y,x+a+1,y+6,x+a-2,y+h,x-a+2,y+h,x-a-1,y+6)
        polygon(k,x-a+2,y+1,x+a-2,y+1,x+a-1,y+6,x+a-3,y+h-2,x-a+3,y+h-2,x-a+1,y+6)
        line(x-a+3,y+4,x-a+4,y+h-4,trim);rr(x-a+2,y+h-4,w-4,3,1,20)
        if(id in listOf(1,3,8)&&h>11){rr(x-5,y+5,10,9,2,20);rr(x-4,y+6,8,6,2,k);line(x-3,y+7,x+3,y+7,trim)}
        if(h>15){line(x-4,y+h-9,x+3,y+h-7,20);if(id in listOf(3,6,10))rr(x-5,y+h-13,10,6,2,trim)}
    }
    private fun waist(x:Int,y:Int,w:Int,id:Int){
        val k=when(id){1,8->27;2,9->26;3,6,10->21;5->24;else->16}
        rr(x-w,y,w*2,13,4,20);rr(x-w+2,y+2,w*2-4,9,3,k)
        rect(x-w+2,y+2,w*2-4,3,20);rr(x-3,y+2,6,4,1,17)
        line(x,y+6,x,y+11,20)
    }
    private fun boot(x:Int,y:Int,w:Int,id:Int){
        val k=when(id){1->25;2->27;3->26;4->16;5->24;6->21;else->17}
        rr(x-w/2-1,y,w+2,9,3,20);rr(x-w/2+1,y+1,w-2,6,2,k);rect(x-w/2+2,y+6,w-4,2,if(id==6)5 else 20)
        if(id==4)rect(x-w/2+2,y+1,w-4,2,25) else for(i in -1..1)line(x-3,y+2+i,x+3,y+2+i,18)
    }
    private fun garments(x:Int,y:Int,s:RobotSeries,rank:Int,a:String,step:Int,wave:Int,cold:Boolean,sitting:Boolean,d:Int,g:Int,o:List<Int>){
        val top=o.getOrElse(2){0};val pants=o.getOrElse(3){0};val shoes=o.getOrElse(4){0}
        val animal=s==RobotSeries.SYMBIONT||s==RobotSeries.MYCELIA
        if(animal){
            if(top>0||g and 2!=0)topBody(x,y+29,if(d==0)48 else 38,31,if(top>0)top else 6,d)
            for(i in 0..3){val l=if(d==0)x-40+i*27 else x-31+i*21;val delta=if(d==0){if(i%2==1)step else -step}else{if(i%2==0)step else -step}
                if(pants>0)trouser(l,y+54+delta,12,21,pants)
                if(shoes>0||g and 32!=0)boot(l,y+75+delta,18,shoes)}
            return
        }
        val id=if(top>0)top else if(g and 2!=0)6 else 0
        val torso=if(d!=0)19 else if(s==RobotSeries.KAGE)23+rank*2 else 31+rank*2
        for(e in listOf(-1,1)){
            val l=if(d==0)x+e*(17+rank*2) else x+e*(9+step)
            val delta=if(d==0&&!sitting)e*step else 0
            if(pants>0)trouser(l,y+(if(sitting)53 else 55)+delta,if(sitting)24 else if(d==0)22 else 16,if(sitting)13 else if(pants==7)15 else 24,pants)
            if(shoes>0||g and 32!=0)boot(l+(if(d==0)0 else d*5),y+(if(sitting)62 else 77)+delta,if(sitting)30 else if(d==0)24 else 21,shoes)
        }
        if(pants>0)waist(x,y+48,if(d==0)29+rank else 18,pants)
        if(d==0){
            for(e in listOf(-1,1)){
                val sx=x+e*(torso-2);val sy=y+30
                val hx=if(cold||sitting)x+e*20 else x+e*(torso+7)
                val hy=if(cold||sitting)y+47 else if(a=="WAVE"&&e==1)y+10+wave*2 else y+60+e*step
                arm(sx,sy,hx,hy,id,g and (if(e<0)4 else 8)!=0)
            }
            if(id>0)topBody(x,y+25,torso,36,id,0)
            // Hands warming at the chest are above, rather than hidden behind the coat.
            if(cold||sitting)for(e in listOf(-1,1)){rr(x+e*20-6,y+44,12,9,4,20);rr(x+e*20-4,y+46,8,5,2,17)}
        }else{
            // The profile shows a near arm over the coat, the far arm is occluded.
            if(id>0)topBody(x,y+25,torso,36,id,d)
            arm(x-d*4,y+31,x-d*(5+step),y+58,id,g and 12!=0)
        }
    }
    fun wardrobeIcon(slot:TwinSlot,id:Int){
        colors[16]=0x318B;colors[17]=0x7358;colors[18]=0xA6FF
        when(slot){
            TwinSlot.TOP->{c.save();c.rotate(12f,27f,24f);sleeve(23,21,20,34,id);c.restore();c.save();c.rotate(-12f,69f,24f);sleeve(73,21,20,34,id);c.restore();topBody(48,18,24,45,id,0)}
            TwinSlot.PANTS->{trouser(34,19,26,if(id==7)24 else 45,id);trouser(62,19,26,if(id==7)24 else 45,id);waist(48,12,27,id)}
            TwinSlot.SHOES->{boot(30,37,30,id);boot(66,37,30,id)}
            else->Unit
        }
    }

    fun campFire(lit:Boolean,ms:Long){
        for(i in 0..4)rr(188+i*7,188-i%2*3,9,6,2,10)
        line(190,188,224,181,27);line(190,181,224,188,27)
        val t=(ms/100%6).toInt()
        if(lit){tri(193,183,207,151-t,222,183,8);tri(198,183,211,159+t,219,183,29);tri(203,183,208,169-t,214,183,7)
            for(i in 0..3){val z=(ms/80+i*7).toInt()%30;circle(202+(i*7+z)%15,152-z,1,7)}}
        else if(t<3){line(201,177,207,177,7);line(205,174,205,180,7)}
    }
    fun weather(c:ClimateScene,ms:Long){
        val t=(ms/50%2000).toInt()
        if(c.weather==ClimateWeather.CLEAR&&!c.night){circle(210,40,10,7);for(i in 0..3){val x=195+i*10;line(x,23,x,27,7)}}
        if(c.season==ClimateSeason.SPRING||c.season==ClimateSeason.SUMMER)for(i in 0..7){val x=if(i<4)5+i*12 else 194+(i-4)*12;line(x,190,x+2,182,6);if(c.season==ClimateSeason.SPRING)circle(x+2,182,2,22)}
        if(c.season==ClimateSeason.WINTER)for(i in 0..12)rr(i*37%235,160+i*13%35,7,2,1,24)
        if(c.weather==ClimateWeather.SNOW)for(i in 0..25)circle((i*37+t/3)%240,20+(i*29+t*2)%178,1+i%2,25)
        if(c.weather==ClimateWeather.RAIN||c.weather==ClimateWeather.STORM)for(i in 0..25){val x=(i*43+t)%240;val y=20+(i*31+t*9)%173;line(x,y,x-3,y+5,26)}
        if(c.weather==ClimateWeather.FOG)for(i in 0..5){val x=(i*47+t/7)%290-45;val y=42+i*23;for(j in 0..8)for(k in 0..47)if((k+j+i)%4==0&&(k-24)*(k-24)*16+(j-4)*(j-4)*576<9216)rect(x+k,y+j,1,1,24)}
        if(c.hot)for(i in 0..5)line(7+i*44,28,10+i*44,37,29)
        if(c.season==ClimateSeason.AUTUMN)for(i in 0..9)rr((i*29+t/2)%240,20+(i*23+t)%176,3,2,1,29)
    }
    private fun eyes(x:Int,y:Int,blink:Boolean,f:RobotFace){
        for(e in listOf(-1,1)){val ex=x+e*21
            when{
                blink||f==RobotFace.SLEEP->rr(ex-11,y-2,22,4,2,18)
                f==RobotFace.HAPPY->arc(ex,y+6,11,true,18)
                f==RobotFace.SAD||f==RobotFace.ANGRY->{rr(ex-9,y-6,18,16,4,18);val d=if(f==RobotFace.ANGRY)-e else e;tri(ex-12,y-13,ex+12,y-13,ex+d*12,y+1,20)}
                f==RobotFace.SURPRISE->{circle(ex,y,11,18);circle(ex,y,5,20)}
                else->{rr(ex-9,y-10,18,21,5,18);rr(ex-5,y-7,5,5,2,19)}
            }
        }
        when(f){RobotFace.SURPRISE->circle(x,y+19,6,18,false);RobotFace.SAD->arc(x,y+23,8,true,18);RobotFace.ANGRY,RobotFace.SLEEP->rr(x-6,y+18,12,3,1,18);else->arc(x,y+12,8,false,18)}
    }
    fun vibration(phase:Int,ms:Long){rect(0,0,240,240,0);val i=if(phase==1)7 else 5;val x=120+if(phase==1)if(ms/80%2==0L)-6 else 6 else 0;rr(x-99,30,198,180,28,10);rr(x-88,43,176,154,22,11);for(e in listOf(-1,1)){val ex=x+e*43;if(phase==1){for(j in -3..3){line(ex-23,78+j,ex+23,124+j,i);line(ex+23,78+j,ex-23,124+j,i)}}else rr(ex-23,99,46,6,3,i)};for(j in 0..2)circle(x,157,(if(phase==1)15 else 8)+j,i,false)}
    fun hud(p:WorldPet,action:RobotAction,link:String,climate:ClimateScene,vib:Int){
        val accent=when(p.series){RobotSeries.KAGE->9;RobotSeries.VALKYRIE,RobotSeries.COMPANION->7;RobotSeries.SYMBIONT,RobotSeries.MYCELIA->6;RobotSeries.GLITCH->8;else->5}
        text(6,6,p.series.name+" "+p.tier.name,accent);text(174,6,"L"+p.level,4);text(212,6,link,6);text(6,204,if(vib==1)"Whoa! Stop shaking!" else if(vib==2)"Oof..." else climate.reading?.let{it.temperature.toInt().toString()+"C "+climate.weather?.name+(if(climate.cold)" COLD" else if(climate.hot)" HOT" else "")}?:action.name,4)
        val values=listOf(p.integrity,p.energy,p.mood)
        for(i in 0..2){val x=5+i*80;val v=values[i].coerceIn(0,100);text(x,217,listOf("HP","BAT","MOOD")[i],4);text(x+40,217,"$v%");rr(x,229,69,6,2,2);if(v>0)rr(x,229,(v*69/100).coerceAtLeast(2),6,2,listOf(6,7,5)[i])}
    }
}

@Composable internal fun EspTwinPanel(p:WorldPet,bridge:Esp32Bridge?,onCare:((Int)->Unit)?=null,onPurchase:((Int)->Boolean)?=null,climate:ClimateScene?=null,onDevForm:((RobotSeries,RobotTier)->Unit)?=null,previewOnly:Boolean=false){
    val foreground=LocalPixubiForeground.current
    val context=LocalContext.current
    val localClimate=rememberClimate(foreground&&climate==null)
    val currentClimate=climate?:localClimate
    SideEffect{bridge?.updateClimate(currentClimate)}
    var outfitRevision by remember{mutableIntStateOf(0)}
    val outfit=remember(p.name,p.series,outfitRevision,previewOnly){TwinWardrobe.worn(context,p,previewOnly)}
    var shop by remember{mutableStateOf(false)}
    var chosen by remember(p.series){mutableStateOf<RobotAction?>(null)}
    var sdCrouch by remember(p.series,p.tier){mutableStateOf(false)}
    var expression by remember(p.series){mutableStateOf<RobotFace?>(null)}
    var event by remember{mutableIntStateOf(0)}
    var clock by remember{mutableLongStateOf(SystemClock.elapsedRealtime())}
    var speech by remember{mutableStateOf<String?>(null)}
    var auto by remember{mutableStateOf(true)}
    var wirePreview by remember{mutableStateOf(false)}
    var legacyGeometry by remember{mutableStateOf(false)}
    var simulatedVib by remember{mutableIntStateOf(0)}
    val effective=(currentClimate.reading?.temperature?.toInt()?:999)+TwinWardrobe.warmth(outfit)
    val cold=effective<=0
    val coldStart=remember(cold,auto,p.series){SystemClock.elapsedRealtime()}
    var campStart by remember{mutableStateOf<Long?>(null)}
    val free=p.mode==WorldMode.AWAKE&&p.mission==null
    val active=if(p.mode!=WorldMode.AWAKE)RobotAction.SLEEP else p.mission?.task?.action?:chosen?:RobotAction.IDLE
    val emotion=if(!free&&p.mode!=WorldMode.AWAKE)RobotFace.SLEEP else expression?:if(currentClimate.hot)RobotFace.SAD else if(p.mood<25)RobotFace.SAD else if(p.mood>75)RobotFace.HAPPY else RobotFace.NEUTRAL
    val vib=if(previewOnly)simulatedVib else bridge?.vibrationPhase?:0
    LaunchedEffect(simulatedVib){if(simulatedVib==1){delay(1600);simulatedVib=2}else if(simulatedVib==2){delay(700);simulatedVib=0}}
    LaunchedEffect(foreground){if(foreground)while(true){clock=SystemClock.elapsedRealtime();delay(33)}}
    LaunchedEffect(free){if(!free){chosen=null;sdCrouch=false;expression=null;speech=null}}
    LaunchedEffect(event){if(event!=0){delay(4000);chosen=null;sdCrouch=false;expression=null;speech=null}}
    LaunchedEffect(foreground,free,auto,cold){
        if(foreground&&free&&auto&&!cold)while(true){
            delay(14000)
            if(chosen==null&&expression==null&&campStart==null){
                val options=listOf(RobotAction.WALK to "Патрулюю територію.",RobotAction.RUN to "Турборежим!",RobotAction.WAVE to "Є хто живий?",RobotAction.JUMP to "Гравітація? Не сьогодні!",RobotAction.SCAN to "Сканую твою кімнату... жартую.",RobotAction.DRONE_SWARM to "Викликаю мікропідкріплення.",RobotAction.HOVER to "Ноги? А навіщо?",RobotAction.HACK to "Завантажую гарний настрій.",RobotAction.ENERGY_SHIELD to "Режим: не чіпати.",RobotAction.TELEPORT to "Пікселі розбіглися!")
                val pick=options.random()
                chosen=pick.first;expression=RobotFace.HAPPY;speech=pick.second;event++
            }
        }
    }
    LaunchedEffect(campStart){if(campStart!=null){delay(20500);campStart=null}}
    val ct=(clock-(campStart?:coldStart)).coerceAtLeast(0)%42000
    val forced=campStart!=null&&clock-(campStart?:clock)<20500
    val time=if(forced)ct+18000 else ct
    val camp=if(free&&chosen==null&&vib==0&&((auto&&cold)||forced))when{
        time in 18000L until 21500L->"CAMP_WALK"
        time in 21500L until 25000L->"CAMP_LIGHT"
        time in 25000L until 35000L->"CAMP_WARM"
        time in 35000L until 38500L->"CAMP_RETURN"
        else->""
    }else ""
    val cycle=if(effective<=-15)5000L else if(effective<=0)8500L else 16000L
    val shiver=effective<=9&&active==RobotAction.IDLE&&camp.isEmpty()&&clock%cycle<(if(effective<=-15)1700 else if(effective<=0)900 else 450)
    val shownAction=if(camp=="CAMP_WALK"||camp=="CAMP_RETURN")RobotAction.WALK else active
    val roam=active==RobotAction.WALK||active==RobotAction.RUN||active==RobotAction.NINJA_DASH
    val t=(clock/80%100).toInt()
    val pos=when(camp){"CAMP_WALK"->50+((time-18000)*45/3500).toInt();"CAMP_RETURN"->95-((time-35000)*45/3500).toInt();"CAMP_LIGHT","CAMP_WARM"->95;else->if(roam)(if(t<50)t else 100-t)*2 else 50}
    val view=when(camp){"CAMP_WALK"->RobotView.RIGHT;"CAMP_RETURN"->RobotView.LEFT;else->if(!roam)RobotView.FRONT else if(t<50)RobotView.RIGHT else RobotView.LEFT}
    val shownFace=when(vib){1->RobotFace.SURPRISE;2->RobotFace.SAD;else->when{camp=="CAMP_WARM"->RobotFace.HAPPY;camp=="CAMP_LIGHT"->RobotFace.NEUTRAL;shiver->RobotFace.SAD;else->emotion}}
    val campSpeech=when(camp){"CAMP_WALK"->"Піду пошукаю тепло.";"CAMP_LIGHT"->"Зараз розпалю вогник.";"CAMP_WARM"->"Ох, нарешті тепло!";"CAMP_RETURN"->"Повертаюся до патруля.";else->null}
    val nativeAction=if(sdCrouch&&free&&vib==0&&bridge?.sdHqActive==true)"CROUCH" else if(vib==0&&camp.isNotEmpty())camp else if(active==RobotAction.IDLE&&vib==0)if(shiver)"TWIN_SHIVER" else "TWIN_IDLE" else null
    SideEffect{bridge?.updatePose(p,if(vib==0)shownAction else RobotAction.IDLE,shownFace,if(vib==0)view else RobotView.FRONT,pos/100f,campSpeech?:speech?:ClimateRules.reaction(currentClimate,p.series),nativeAction=nativeAction)}
    fun mirrorFrame(a:RobotAction, v:RobotView, time:Long, px:Int, live:Boolean,geometry:Boolean=bridge?.geometrySupported==true):ByteArray {
        val width=if(geometry)ColorFrameCodec.SCENE_WIDTH else ColorFrameCodec.WIDTH
        val height=if(geometry)ColorFrameCodec.SCENE_HEIGHT else ColorFrameCodec.HEIGHT
        val bitmap=android.graphics.Bitmap.createBitmap(width,height,android.graphics.Bitmap.Config.ARGB_8888)
        try {
            val c=NativeCanvas(bitmap)
            val scale=width/240f
            c.scale(scale,if(geometry)scale else height/179f);c.translate(0f,-20f)
            c.clipRect(0f,20f,240f,199f)
            val painter=TwinPainter(c)
            painter.room(p.series,currentClimate.night)
            if(!live)bitmap.eraseColor(android.graphics.Color.TRANSPARENT)
            if(live){painter.weather(currentClimate,time);if(camp.isNotEmpty())painter.campFire(camp=="CAMP_WARM"||camp=="CAMP_RETURN",time)}
            painter.robot(p.series,p.tier.ordinal,a,if(live)shownFace else RobotFace.NEUTRAL,v,px,time,TwinWardrobe.accent(p),TwinWardrobe.gear(p),outfit,if(live)vib else 0,live&&shiver,if(live)camp else "",currentClimate.cold,currentClimate.hot)
            val pixels=IntArray(width*height);bitmap.getPixels(pixels,0,width,0,0,width,height)
            return ColorFrameCodec.pack(pixels,kind=if(geometry)ColorFrameCodec.SCENE else 0)
        } finally {bitmap.recycle()}
    }
    LaunchedEffect(bridge,p.name,p.series,p.tier,outfit,TwinWardrobe.accent(p),TwinWardrobe.gear(p),currentClimate.night,bridge?.colorFramesSupported,bridge?.geometrySupported,bridge?.sdHqActive){
        if(bridge?.sdHqActive==true){bridge.clearAnimationPack();bridge.clearFrame()}
        else if(bridge?.colorFramesSupported==true){
            bridge.updateAnimationPack(listOf(
                mirrorFrame(RobotAction.WALK,RobotView.RIGHT,200L,120,false),
                mirrorFrame(RobotAction.WALK,RobotView.RIGHT,800L,120,false),
                mirrorFrame(RobotAction.WALK,RobotView.LEFT,200L,120,false),
                mirrorFrame(RobotAction.WALK,RobotView.LEFT,800L,120,false),
                mirrorFrame(RobotAction.IDLE,RobotView.FRONT,400L,120,false),
                mirrorFrame(RobotAction.IDLE,RobotView.FRONT,3100L,120,false),
                mirrorFrame(RobotAction.SLEEP,RobotView.FRONT,400L,120,false),
                mirrorFrame(RobotAction.WAVE,RobotView.FRONT,500L,120,false)))
        }
    }
    if(bridge?.colorFramesSupported==true && !bridge.sdHqActive && foreground){
        val tick=clock/350
        LaunchedEffect(tick,bridge,bridge.geometrySupported){bridge.updateFrame(mirrorFrame(if(vib==0)shownAction else RobotAction.IDLE,if(vib==0)view else RobotView.FRONT,clock,if(camp=="CAMP_LIGHT"||camp=="CAMP_WARM")134 else 78+84*pos/100,true))}
    }
    DisposableEffect(bridge){onDispose{bridge?.clearPose();bridge?.clearAnimationPack()}}
    Text(if(previewOnly)"DEV · ST7789 240 × 240" else "ESP32 · цифровий двійник",style=MaterialTheme.typography.titleLarge)
    Text(p.name+" · "+p.tier.title+" · рівень "+p.level)
    if(onDevForm!=null){
        Text("DEV · Серія та еволюція",style=MaterialTheme.typography.titleMedium)
        Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(4.dp)){
            RobotSeries.entries.forEach{s->FilterChip(s==p.series,{onDevForm(s,p.tier)},label={Text(s.title)})}
        }
        Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(4.dp)){
            RobotTier.entries.forEach{tier->FilterChip(tier==p.tier,{onDevForm(p.series,tier)},label={Text(tier.title)})}
        }
    }
    Text(bridge?.status?:"Віртуальний режим · без пристрою",style=MaterialTheme.typography.bodySmall)
    if(previewOnly){
        Text("Локальний емулятор · без Bluetooth · прогрес бази не змінюється",style=MaterialTheme.typography.bodySmall)
        Row(Modifier.fillMaxWidth(),verticalAlignment=androidx.compose.ui.Alignment.CenterVertically){
            Text("Імітація стисненого кадру ESP",Modifier.weight(1f));Switch(wirePreview,{wirePreview=it})
        }
        if(wirePreview)Row(Modifier.fillMaxWidth(),verticalAlignment=androidx.compose.ui.Alignment.CenterVertically){
            Text("Старий формат 80 × 72",Modifier.weight(1f));Switch(legacyGeometry,{legacyGeometry=it})
        }
        OutlinedButton(onClick={simulatedVib=1}){Text("Імітація струшування")}
    }
    // Actual 240x240 raster target, with nearest-neighbor enlargement on Android.
    val lcd=remember{android.graphics.Bitmap.createBitmap(240,240,android.graphics.Bitmap.Config.RGB_565)}
    val lcdCanvas=remember(lcd){NativeCanvas(lcd)}
    val lcdPaint=remember{Paint().apply{isFilterBitmap=false;isAntiAlias=false}}
    val wirePixels=remember{IntArray(240*179)}
    val tick=clock/350
    val wireFrame=remember(wirePreview,legacyGeometry,tick,p.series,p.tier,p.skin,outfit,shownAction,shownFace,view,vib){
        if(previewOnly&&wirePreview&&vib==0)mirrorFrame(shownAction,view,clock,if(camp=="CAMP_LIGHT"||camp=="CAMP_WARM")134 else 78+84*pos/100,true,!legacyGeometry) else null
    }
    Canvas(Modifier.fillMaxWidth().aspectRatio(1f)){
        val draw=TwinPainter(lcdCanvas)
        draw.room(p.series,currentClimate.night)
        if(vib!=0)draw.vibration(vib,clock)
        else {
            if(wireFrame!=null){
                val sw=if(legacyGeometry)80 else 88;val sh=if(legacyGeometry)72 else 66
                val dh=if(legacyGeometry)179 else 180
                val palette=IntArray(16){i->
                    val rgb=((wireFrame[2*i].toInt() and 255) shl 8) or (wireFrame[2*i+1].toInt() and 255)
                    android.graphics.Color.rgb(((rgb shr 11) and 31)*255/31,((rgb shr 5) and 63)*255/63,(rgb and 31)*255/31)
                }
                for(y in 0 until 179)for(x in 0 until 240){
                    val sx=x*sw/240;val sy=y*sh/dh
                    val packed=wireFrame[32+sy*(sw/2)+sx/2].toInt() and 255
                    wirePixels[y*240+x]=palette[if(sx%2==0)packed shr 4 else packed and 15]
                }
                lcd.setPixels(wirePixels,0,240,0,20,240,179)
            }else{
                draw.weather(currentClimate,clock)
                if(camp.isNotEmpty())draw.campFire(camp=="CAMP_WARM"||camp=="CAMP_RETURN",clock)
                draw.robot(p.series,p.tier.ordinal,shownAction,shownFace,view,if(camp=="CAMP_LIGHT"||camp=="CAMP_WARM")134 else 78+84*pos/100,clock,TwinWardrobe.accent(p),TwinWardrobe.gear(p),outfit,vib,shiver,camp,currentClimate.cold,currentClimate.hot)
            }
            draw.hud(p,active,if(bridge?.status?.startsWith("Підключено")==true)if(bridge.transport=="bluetooth")"BT" else "WF" else "SIM",currentClimate,vib)
        }
        drawContext.canvas.nativeCanvas.drawBitmap(lcd,null,RectF(0f,0f,size.width,size.height),lcdPaint)
    }
    if(previewOnly)Text(if(wirePreview) "Передавання: "+(if(legacyGeometry)"80 × 72" else "88 × 66")+" · 15 кольорів · 3072 байти" else "Полотно: 240 × 240 · RGB565 · без стиснення",style=MaterialTheme.typography.bodySmall)
    ClimateStatus(currentClimate)
    if(bridge?.sdHqActive==true)Text("ESP32: оригінальні кадри з SD · 240 × 240. Набір рухів залежить від форми роботика.",style=MaterialTheme.typography.bodySmall)
    OutlinedButton(onClick={shop=!shop},modifier=Modifier.fillMaxWidth()){Text(if(shop)"Закрити магазин ESP" else "Магазин одягу ESP")}
    if(shop)TwinShop(p,onPurchase,preview=previewOnly){outfitRevision++}
    Text(campSpeech?:speech?: ClimateRules.reaction(currentClimate,p.series)?: "Спільний прогрес із основним роботиком. Візуальні дії не витрачають ресурсів.",style=MaterialTheme.typography.bodySmall)
    if(onCare!=null)Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)){
        listOf("Заряд","Ремонт","Синхронізація").forEachIndexed{i,label->OutlinedButton(onClick={onCare(i)},enabled=free){Text(label)}}
    }
    Row(Modifier.fillMaxWidth(),verticalAlignment=androidx.compose.ui.Alignment.CenterVertically){Text("Самостійні приколи",Modifier.weight(1f));Switch(auto,{auto=it})}
    OutlinedButton(enabled=free,onClick={chosen=null;sdCrouch=false;expression=null;campStart=SystemClock.elapsedRealtime()},modifier=Modifier.fillMaxWidth()){Text("Розпалити вогнище")}
    if(bridge?.sdHqActive==true&&p.series==RobotSeries.KAGE&&p.tier==RobotTier.MK1){
        FilterChip(selected=sdCrouch,onClick={sdCrouch=true;chosen=RobotAction.IDLE;campStart=null;speech="Присідання";event++},enabled=free,label={Text("Присісти · ESP32")})
    }
    Text("Приколи та анімації")
    RobotAction.entries.chunked(3).forEach{row->Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(4.dp)){row.forEach{a->FilterChip(selected=chosen==a&&!sdCrouch,onClick={chosen=a;sdCrouch=false;expression=when(a){RobotAction.ATTACK->RobotFace.ANGRY;RobotAction.SLEEP->RobotFace.SLEEP;RobotAction.SCAN->RobotFace.SURPRISE;else->RobotFace.HAPPY};speech=a.title+"!";event++},enabled=free,label={Text(a.title,maxLines=2)},modifier=Modifier.weight(1f))}}}
    Text("Емоції")
    RobotFace.entries.chunked(3).forEach{row->Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(4.dp)){row.forEach{f->FilterChip(selected=expression==f,onClick={expression=f;event++},enabled=free,label={Text(f.title)},modifier=Modifier.weight(1f))}}}
}

@Composable internal fun TwinWardrobeIcon(slot:TwinSlot,id:Int,modifier:Modifier=Modifier){
    Canvas(modifier){
        val native=drawContext.canvas.nativeCanvas
        val scale=minOf(size.width/96f,size.height/76f)
        native.save()
        native.translate((size.width-96f*scale)/2,(size.height-76f*scale)/2)
        native.scale(scale,scale)
        TwinPainter(native).wardrobeIcon(slot,id)
        native.restore()
    }
}
