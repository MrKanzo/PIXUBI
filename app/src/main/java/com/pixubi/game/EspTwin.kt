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
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

// Coordinates and RGB565 colors follow the native ST7789 Twin firmware.
private class TwinPainter(private val c:NativeCanvas){
    private val p=Paint().apply{isAntiAlias=false;typeface=Typeface.MONOSPACE}
    private val colors=intArrayOf(0x0843,0x1128,0x19AB,0xFFFF,0xA65A,0x07FF,0x47EA,0xFFE0,0xFA68,0xC39F,0x8412,0,0x10A6,0x32AC,0x2129,0x4B2E,0,0,0,0xF7BF,0x0843,0x29AA,0xFBAE,0x7DFF)
    private fun rgb(v:Int):Int=android.graphics.Color.rgb(((v shr 11)and 31)*255/31,((v shr 5)and 63)*255/63,(v and 31)*255/31)
    private fun ink(i:Int){p.color=rgb(colors[i]);p.style=Paint.Style.FILL}
    fun rr(x:Int,y:Int,w:Int,h:Int,r:Int,i:Int){if(w<=0||h<=0)return;ink(i);c.drawRoundRect(x.toFloat(),y.toFloat(),(x+w).toFloat(),(y+h).toFloat(),r.toFloat(),r.toFloat(),p)}
    fun rect(x:Int,y:Int,w:Int,h:Int,i:Int)=rr(x,y,w,h,0,i)
    fun line(x:Int,y:Int,u:Int,v:Int,i:Int){ink(i);p.strokeWidth=1f;c.drawLine(x.toFloat(),y.toFloat(),u.toFloat(),v.toFloat(),p)}
    fun circle(x:Int,y:Int,r:Int,i:Int,fill:Boolean=true){ink(i);if(!fill){p.style=Paint.Style.STROKE;p.strokeWidth=1f};c.drawCircle(x.toFloat(),y.toFloat(),r.toFloat(),p)}
    fun arc(x:Int,y:Int,r:Int,top:Boolean,i:Int){ink(i);p.style=Paint.Style.STROKE;p.strokeWidth=2f;c.drawArc(RectF((x-r).toFloat(),(y-r).toFloat(),(x+r).toFloat(),(y+r).toFloat()),if(top)180f else 0f,180f,false,p)}
    fun tri(x:Int,y:Int,u:Int,v:Int,a:Int,b:Int,i:Int){ink(i);val q=Path().apply{moveTo(x.toFloat(),y.toFloat());lineTo(u.toFloat(),v.toFloat());lineTo(a.toFloat(),b.toFloat());close()};c.drawPath(q,p)}
    fun text(x:Int,y:Int,t:String,i:Int=3){ink(i);p.textSize=8f;c.drawText(t,x.toFloat(),(y+7).toFloat(),p)}
    fun room(s:RobotSeries){
        val bg=when(s){
            RobotSeries.KAGE->intArrayOf(0x10A8,0x31A9,0x2128,0x7049)
            RobotSeries.COMPANION,RobotSeries.MYCELIA->intArrayOf(0x11A7,0x3BAA,0x2289,0x54EC)
            RobotSeries.GLITCH->intArrayOf(0x20A8,0x41AA,0x2929,0x798D)
            RobotSeries.VALKYRIE->intArrayOf(0x21CA,0x6C51,0x39CA,0xB5AD)
            RobotSeries.NEXUS->intArrayOf(0x0847,0x1ACE,0x112A,0x23F3)
            RobotSeries.SYMBIONT->intArrayOf(0x1083,0x3989,0x2146,0x5368)
            else->intArrayOf(0x10A6,0x32AC,0x2129,0x4B2E)
        }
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
    fun robot(s:RobotSeries,rank:Int,action:RobotAction,face:RobotFace,view:RobotView,x:Int,ms:Long){
        val pal=arrayOf(intArrayOf(0x38D1,0x85BC,0x07FF),intArrayOf(0xB2B0,0xF55B,0xFD1B),intArrayOf(0x318B,0x7358,0xA6FF),intArrayOf(0x4910,0xA2B9,0xFA68),intArrayOf(0x8C65,0xE6CB,0xFFE0),intArrayOf(0x2354,0x4E1F,0x07FF),intArrayOf(0x2AC5,0x77A8,0xBFE0),intArrayOf(0x3BCB,0xA6D2,0x7FF6))
        pal[s.ordinal].copyInto(colors,16)
        val a=action.name
        val animal=s==RobotSeries.SYMBIONT||s==RobotSeries.MYCELIA
        val walking=a in listOf("WALK","RUN","NINJA_DASH")
        val tick=(ms/100%12).toInt();val wave=if(tick<6)tick else 12-tick
        val lift=if(a=="JUMP")wave*4 else if(a=="HOVER"||a=="BIO_FLIGHT")12+wave else 0
        val y=92-lift+if(a=="SLEEP")4 else if(walking)wave/2 else wave/3
        val step=if(walking)if(tick<6)5 else -5 else 0
        val w=(if(s==RobotSeries.KAGE)43 else if(animal)45 else 49)+rank*2
        c.save();c.clipRect(0,20,240,199)
        rr(x-49,184,98,8,4,2)
        if(rank>=3||s==RobotSeries.VALKYRIE||a=="BIO_FLIGHT")for(e in listOf(-1,1)){tri(x+e*23,y+25,x+e*67,y-25,x+e*57,y+53,16);tri(x+e*30,y+23,x+e*62,y-14,x+e*51,y+42,18)}
        if(animal){
            rr(x-55,y+22,110,44,15,20);rr(x-52,y+24,104,36,12,16)
            for(i in 0..3){val l=x-49+i*27;val d=if(i%2==1)step else -step;rr(l,y+53+d,18,29,5,20);rr(l+3,y+54+d,12,23,4,17)}
            for(i in 0..2){val l=x-30+i*30;if(s==RobotSeries.MYCELIA){circle(l,y+29,13,16);circle(l,y+25,10,17);circle(l,y+22,3,18)}else tri(l-8,y+35,l,y+9,l+8,y+35,18)}
        }else{
            for(e in listOf(-1,1)){val l=x+e*(17+rank*2);rr(l-12,y+54+e*step,24,32,6,20);rr(l-9,y+55+e*step,18,24,4,17);rr(l-13,y+77+e*step,26,9,3,16);rr(l-8,y+78+e*step,16,3,1,18)}
            rr(x-31-rank*2,y+24,62+rank*4,43,12,20);rr(x-28-rank*2,y+25,56+rank*4,36,10,16);rr(x-24,y+27,48,16,6,17);circle(x,y+43,12,20);circle(x,y+43,8,18);circle(x-2,y+40,3,19)
            for(e in listOf(-1,1)){val l=x+e*(42+rank*2);val ay=y+28+if(a=="WAVE"&&e==1)-32+wave*2 else e*step;rr(l-9,ay,18,34,7,20);rr(l-6,ay+2,12,25,5,17);rr(l-8,ay+25,16,10,4,16)}
        }
        if(s==RobotSeries.COMPANION)for(e in listOf(-1,1)){rr(x+e*(w-4)-8,y-29,16,65+rank*5,7,16);rr(x+e*(w-4)-5,y-25,10,56+rank*5,5,17)}
        if(s==RobotSeries.KAGE){tri(x-w,y+17,x-w-20,y+50,x-w+12,y+32,18);rr(x+39,y+27,7,46,2,20);line(x+42,y+28,x+66,y-21,19)}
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
        c.restore()
    }
    private fun eyes(x:Int,y:Int,blink:Boolean,f:RobotFace){
        for(e in listOf(-1,1)){val ex=x+e*21
            when{
                blink||f==RobotFace.SLEEP->rr(ex-11,y-2,22,4,2,18)
                f==RobotFace.HAPPY->arc(ex,y+6,11,true,18)
                f==RobotFace.SAD||f==RobotFace.ANGRY->{rr(ex-9,y-6,18,16,4,18);val d=if(f==RobotFace.ANGRY)e else -e;tri(ex-12,y-13,ex+12,y-13,ex+d*12,y+1,20)}
                f==RobotFace.SURPRISE->{circle(ex,y,11,18);circle(ex,y,5,20)}
                else->{rr(ex-9,y-10,18,21,5,18);rr(ex-5,y-7,5,5,2,19)}
            }
        }
        when(f){RobotFace.SURPRISE->circle(x,y+19,6,18,false);RobotFace.SAD->arc(x,y+23,8,true,18);RobotFace.ANGRY,RobotFace.SLEEP->rr(x-6,y+18,12,3,1,18);else->arc(x,y+12,8,false,18)}
    }
    fun vibration(phase:Int,ms:Long){rect(0,0,240,240,0);val i=if(phase==1)7 else 5;val x=120+if(phase==1)if(ms/80%2==0L)-6 else 6 else 0;rr(x-99,30,198,180,28,10);rr(x-88,43,176,154,22,11);for(e in listOf(-1,1)){val ex=x+e*43;if(phase==1){for(j in -3..3){line(ex-23,78+j,ex+23,124+j,i);line(ex+23,78+j,ex-23,124+j,i)}}else rr(ex-23,99,46,6,3,i)};for(j in 0..2)circle(x,157,(if(phase==1)15 else 8)+j,i,false)}
    fun hud(p:WorldPet,action:RobotAction,link:String){
        val accent=when(p.series){RobotSeries.KAGE->9;RobotSeries.VALKYRIE,RobotSeries.COMPANION->7;RobotSeries.SYMBIONT,RobotSeries.MYCELIA->6;RobotSeries.GLITCH->8;else->5}
        text(6,6,p.series.name+" "+p.tier.name,accent);text(174,6,"L"+p.level,4);text(212,6,link,6);text(6,204,action.name,4)
        val values=listOf(p.integrity,p.energy,p.mood)
        for(i in 0..2){val x=5+i*80;val v=values[i].coerceIn(0,100);text(x,217,listOf("HP","BAT","MOOD")[i],4);text(x+40,217,"$v%");rr(x,229,69,6,2,2);if(v>0)rr(x,229,(v*69/100).coerceAtLeast(2),6,2,listOf(6,7,5)[i])}
    }
}

@Composable internal fun EspTwinPanel(p:WorldPet,bridge:Esp32Bridge?,onCare:((Int)->Unit)?=null){
    val foreground=LocalPixubiForeground.current
    var chosen by remember(p.series){mutableStateOf<RobotAction?>(null)}
    var expression by remember(p.series){mutableStateOf<RobotFace?>(null)}
    var event by remember{mutableIntStateOf(0)}
    var clock by remember{mutableLongStateOf(SystemClock.elapsedRealtime())}
    var speech by remember{mutableStateOf<String?>(null)}
    var auto by remember{mutableStateOf(true)}
    val free=p.mode==WorldMode.AWAKE&&p.mission==null
    val active=if(p.mode!=WorldMode.AWAKE)RobotAction.SLEEP else p.mission?.task?.action?:chosen?:RobotAction.IDLE
    val emotion=if(!free&&p.mode!=WorldMode.AWAKE)RobotFace.SLEEP else expression?:if(p.mood<25)RobotFace.SAD else if(p.mood>75)RobotFace.HAPPY else RobotFace.NEUTRAL
    val vib=bridge?.vibrationPhase?:0
    LaunchedEffect(foreground){if(foreground)while(true){clock=SystemClock.elapsedRealtime();delay(50)}}
    LaunchedEffect(free){if(!free){chosen=null;expression=null;speech=null}}
    LaunchedEffect(event){if(event!=0){delay(4000);chosen=null;expression=null;speech=null}}
    LaunchedEffect(foreground,free,auto){
        if(foreground&&free&&auto)while(true){
            delay(14000)
            if(chosen==null&&expression==null){
                val options=listOf(RobotAction.WAVE to "Є хто живий?",RobotAction.JUMP to "Гравітація? Не сьогодні!",RobotAction.SCAN to "Сканую твою кімнату... жартую.",RobotAction.DRONE_SWARM to "Викликаю мікропідкріплення.",RobotAction.HOVER to "Ноги? А навіщо?",RobotAction.HACK to "Завантажую гарний настрій.",RobotAction.ENERGY_SHIELD to "Режим: не чіпати.",RobotAction.TELEPORT to "Пікселі розбіглися!")
                val pick=options.random()
                chosen=pick.first;expression=RobotFace.HAPPY;speech=pick.second;event++
            }
        }
    }
    val roam=active==RobotAction.WALK||active==RobotAction.RUN||active==RobotAction.NINJA_DASH
    val t=(clock/80%100).toInt()
    val pos=if(roam)(if(t<50)t else 100-t)*2 else 50
    val view=if(!roam)RobotView.FRONT else if(t<50)RobotView.RIGHT else RobotView.LEFT
    val shownFace=when(vib){1->RobotFace.SURPRISE;2->RobotFace.SAD;else->emotion}
    SideEffect{bridge?.updatePose(p,if(vib==0)active else RobotAction.IDLE,shownFace,view,pos/100f,null)}
    DisposableEffect(bridge){onDispose{bridge?.clearPose()}}
    Text("ESP32 · цифровий двійник",style=MaterialTheme.typography.titleLarge)
    Text(p.name+" · "+p.tier.title+" · рівень "+p.level)
    Text(bridge?.status?:"Віртуальний режим · без пристрою",style=MaterialTheme.typography.bodySmall)
    Canvas(Modifier.fillMaxWidth().aspectRatio(1f)){
        val canvas=drawContext.canvas.nativeCanvas
        canvas.save();canvas.scale(size.width/240f,size.height/240f)
        val draw=TwinPainter(canvas)
        if(vib!=0)draw.vibration(vib,clock)else{draw.room(p.series);draw.robot(p.series,p.tier.ordinal,active,emotion,view,78+84*pos/100,clock);draw.hud(p,active,if(bridge?.status?.startsWith("Підключено")==true)if(bridge?.transport=="bluetooth")"BT" else "WF" else "SIM")}
        canvas.restore()
    }
    Text(speech?: "Спільний прогрес із основним роботиком. Візуальні дії не витрачають ресурсів.",style=MaterialTheme.typography.bodySmall)
    if(onCare!=null)Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)){
        listOf("Заряд","Ремонт","Синхронізація").forEachIndexed{i,label->OutlinedButton(onClick={onCare(i)},enabled=free){Text(label)}}
    }
    Row(Modifier.fillMaxWidth(),verticalAlignment=androidx.compose.ui.Alignment.CenterVertically){Text("Самостійні приколи",Modifier.weight(1f));Switch(auto,{auto=it})}
    Text("Приколи та анімації")
    RobotAction.entries.chunked(3).forEach{row->Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(4.dp)){row.forEach{a->FilterChip(selected=chosen==a,onClick={chosen=a;expression=when(a){RobotAction.ATTACK->RobotFace.ANGRY;RobotAction.SLEEP->RobotFace.SLEEP;RobotAction.SCAN->RobotFace.SURPRISE;else->RobotFace.HAPPY};speech=a.title+"!";event++},enabled=free,label={Text(a.title,maxLines=2)},modifier=Modifier.weight(1f))}}}
    Text("Емоції")
    RobotFace.entries.chunked(3).forEach{row->Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(4.dp)){row.forEach{f->FilterChip(selected=expression==f,onClick={expression=f;event++},enabled=free,label={Text(f.title)},modifier=Modifier.weight(1f))}}}
}
