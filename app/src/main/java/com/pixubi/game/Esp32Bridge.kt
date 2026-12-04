package com.pixubi.game

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import android.bluetooth.BluetoothSocket
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.text.input.PasswordVisualTransformation
import java.io.IOException
import java.util.UUID
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

internal class Esp32Bridge(context:Context){
    private val app=context.applicationContext
    private val prefs=app.getSharedPreferences("pixubi_esp32",Context.MODE_PRIVATE)
    var enabled by mutableStateOf(!BuildConfig.PLAY_DISTRIBUTION&&prefs.getBoolean("enabled",false))
        private set
    var status by mutableStateOf("Не підключено")
        private set
    var transport by mutableStateOf(prefs.getString("transport","wifi") ?: "wifi")
        private set
    var deviceAddress by mutableStateOf(prefs.getString("bt_address","") ?: "")
        private set
    var pairingKey by mutableStateOf("")
        private set
    fun chooseTransport(value:String){
        transport=value
        prefs.edit().putString("transport",value).apply()
        status="Пошук ESP32…"
    }
    fun chooseDevice(address:String){
        deviceAddress=address
        prefs.edit().putString("bt_address",address).apply()
    }
    fun savePairingKey(value:String){pairingKey=value.trim().take(32)}
    fun bluetoothPermission()=Build.VERSION.SDK_INT<31 ||
        app.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)==PackageManager.PERMISSION_GRANTED
    fun scanPermission()=Build.VERSION.SDK_INT>=31 && bluetoothPermission() &&
        app.checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN)==PackageManager.PERMISSION_GRANTED
    @SuppressLint("MissingPermission")
    fun startSearch():Boolean=scanPermission()&&runCatching{adapter?.startDiscovery()==true}.getOrDefault(false)
    @SuppressLint("MissingPermission")
    fun stopSearch(){if(scanPermission())runCatching{adapter?.cancelDiscovery()}}
    @SuppressLint("MissingPermission")
    fun pair(address:String):Boolean{
        if(!bluetoothPermission())return false
        stopSearch()
        return runCatching{
            val device=adapter?.getRemoteDevice(address)?:return false
            device.bondState==BluetoothDevice.BOND_BONDED||device.bondState==BluetoothDevice.BOND_BONDING||device.createBond()
        }.getOrDefault(false)
    }
    var searching by mutableStateOf(false)
        private set
    fun searchState(value:Boolean){searching=value}
    private val adapter get()=app.getSystemService(BluetoothManager::class.java)?.adapter
    @SuppressLint("MissingPermission")
    fun pairedDevices():List<Pair<String,String>>{
        if(!bluetoothPermission())return emptyList()
        return runCatching{
            adapter?.bondedDevices.orEmpty().map{(it.name?:"Bluetooth") to it.address}
                .sortedWith(compareBy<Pair<String,String>>{!it.first.startsWith("PIXUBI",ignoreCase=true)}.thenBy{it.first})
        }.getOrDefault(emptyList())
    }
    private var climate:ClimateScene?=null
    fun updateClimate(value:ClimateScene){climate=value}
    private var pet:WorldPet?=WorldStorage.load(app)
    private data class Pose(val action:String,val face:String,val view:String,val x:Int,val speech:String)
    private var pose:Pose?=null
    var framesSupported by mutableStateOf(false)
        private set
    var colorFramesSupported by mutableStateOf(false)
        private set
    var geometrySupported by mutableStateOf(false)
        private set
    var sdHqActive by mutableStateOf(false)
        private set
    @Volatile private var animationPack:List<ByteArray>?=null
    fun updateAnimationPack(pack:List<ByteArray>){animationPack=pack}
    fun clearAnimationPack(){animationPack=null}
    @Volatile private var latestFrame:ByteArray?=null
    fun updateFrame(frame:ByteArray){latestFrame=frame}
    fun clearFrame(){latestFrame=null}
    // 0 normal, 1 shake, 2 recovery. Read from ESP32, never echoed back as a sensor command.
    var vibrationPhase by mutableIntStateOf(0)
        private set
    private data class Exchange(val message:String,val frames:Boolean=false,val vibration:Int=0,val color:Boolean=false,val geometry:Boolean=false,val sdHq:Boolean=false)
    private fun vibrationFrom(response:String):Int?{
        val fields=response.split('|')
        if(fields.size!=4||fields[0]!="VIB/1"||fields[1].toLongOrNull()==null||fields[2].toLongOrNull()==null)return null
        return fields[3].toIntOrNull()?.takeIf{it in 0..2}
    }
    fun setSyncEnabled(value:Boolean){
        enabled=value&&!BuildConfig.PLAY_DISTRIBUTION
        prefs.edit().putBoolean("enabled",enabled).apply()
        status=if(enabled)"Пошук ESP32…" else "Вимкнено"
        if(!enabled){vibrationPhase=0;sdHqActive=false}
    }
    fun updatePet(p:WorldPet?){pet=p}
    fun updatePose(p:WorldPet,action:RobotAction,face:RobotFace,view:RobotView,x:Float,speech:String?,nativeAction:String?=null){
        pet=p
        pose=Pose(nativeAction?:action.name,face.name,view.name,(x*100).toInt().coerceIn(0,100),speech.orEmpty())
    }
    fun clearPose(){pose=null;clearFrame()}
    private fun payload():Map<String,String>?{
        val p=pet?:return null
        val a=pose
        val action=a?.action?:if(p.mode!=WorldMode.AWAKE)"SLEEP" else p.mission?.task?.action?.name?:"IDLE"
        return linkedMapOf("series" to p.series.name,"tier" to p.tier.name,"level" to p.level.toString(),
            "energy" to p.energy.toString(),"hp" to p.integrity.toString(),"mood" to p.mood.toString(),
            "action" to if(sdHqActive)SdHqActions.normalized(action) else action,
            "face" to (a?.face?:if(p.mode!=WorldMode.AWAKE)"SLEEP" else if(p.mood<25)"SAD" else "NEUTRAL"),
            "view" to (a?.view?:"FRONT"),"x" to (a?.x?:50).toString(),
            "speech" to oledText(a?.speech.orEmpty()),"weather" to (climate?.weather?.name?:"UNKNOWN"),"temp" to (climate?.reading?.temperature?.toInt()?:999).toString(),"night" to (if(climate?.night==true)1 else 0).toString(),"season" to (climate?.season?.name?:"UNKNOWN"),"accent" to TwinWardrobe.accent(p).toString(),"gear" to TwinWardrobe.gear(p).toString(),"outfit" to TwinWardrobe.worn(app,p).joinToString(","))
    }
    suspend fun runSync(){
        val mode=transport
        val address=deviceAddress
        val key=pairingKey
        val session=BluetoothSession()
        val wifiSession=WifiSession()
        framesSupported=false; colorFramesSupported=false;geometrySupported=false;sdHqActive=false;latestFrame=null;animationPack=null
        try{
            while(enabled){
                if(mode=="bluetooth"&&searching){session.close();delay(400);continue}
                val data=payload()
                val image=latestFrame
                val result=withContext(Dispatchers.IO){
                    try{
                        if(mode=="bluetooth")bluetoothExchange(session,address,key,data,image) else exchange(wifiSession,data,image)
                    }catch(e:CancellationException){throw e}catch(e:Exception){
                        val stage=session.stage
                        session.close()
                        wifiSession.reset()
                        Exchange(if(mode=="bluetooth")"Немає Bluetooth-зв'язку · "+stage+" · "+(e.message?.take(100)?:e.javaClass.simpleName)
                        else "Немає зв'язку · перевір Wi-Fi та прошивку")
                    }
                }
                if(enabled){
                    if(result.sdHq&&!sdHqActive){latestFrame=null;animationPack=null}
                    status=result.message;framesSupported=result.frames;colorFramesSupported=result.color;geometrySupported=result.geometry;vibrationPhase=result.vibration;sdHqActive=result.sdHq
                }
                delay(if(result.message.startsWith("Підключено"))if(result.frames)220L else 650L else 2500L)
            }
        }finally{session.close();framesSupported=false;colorFramesSupported=false;geometrySupported=false;sdHqActive=false;vibrationPhase=0}
    }
    private class BluetoothSession{
        var socket:BluetoothSocket?=null
        var stage="RFCOMM"
        var frames=false
        var twin=false
        var color=false
        var geometry=false
        val sdHq=SdHqSession()
        var cache=0
        var savedPack:List<ByteArray>?=null
        var pendingPack:List<ByteArray>?=null
        var cacheSlot=0
        var cacheId=""
        var vibrationSupported:Boolean?=null
        var lastSent:ByteArray?=null
        fun close(){runCatching{socket?.close()};socket=null;frames=false;twin=false;color=false;geometry=false;cache=0;savedPack=null;pendingPack=null;cacheSlot=0;cacheId="";sdHq.reset();vibrationSupported=null;lastSent=null}
        fun command(line:String):String{
            stage=line.substringBefore('|')
            val s=socket?:throw IOException("No socket")
            s.outputStream.write((line+"\n").toByteArray(Charsets.UTF_8))
            s.outputStream.flush()
            val input=s.inputStream
            val result=StringBuilder()
            val end=SystemClock.elapsedRealtime()+5000
            while(SystemClock.elapsedRealtime()<end){
                if(input.available()==0){Thread.sleep(15);continue}
                val c=input.read()
                if(c<0)throw IOException("Disconnected")
                if(c==10)return result.toString().trim()
                if(result.length>=64)throw IOException("Invalid response")
                result.append(c.toChar())
            }
            throw IOException("Timeout")
        }
    }
    @SuppressLint("MissingPermission")
    private fun bluetoothExchange(session:BluetoothSession,address:String,key:String,data:Map<String,String>?,image:ByteArray?):Exchange{
        if(!bluetoothPermission())return Exchange("Дозволь доступ до пристроїв поблизу")
        val a=adapter?:return Exchange("Bluetooth недоступний")
        if(!a.isEnabled){session.close();return Exchange("Увімкни Bluetooth")}
        if(address.isBlank())return Exchange("Вибери сполучений PIXUBI-BT")
        if(key.length<8)return Exchange("Введи пароль з дисплея")
        if(session.socket==null){
            val device=a.bondedDevices.firstOrNull{it.address==address}?:return Exchange("Спочатку сполучи PIXUBI-BT в Android")
            stopSearch()
            val uuid=UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
            session.stage="RFCOMM secure"
            val secure=device.createRfcommSocketToServiceRecord(uuid)
            session.socket=secure
            try{secure.connect()}catch(e:IOException){
                session.close()
                session.stage="RFCOMM fallback"
                val fallback=device.createInsecureRfcommSocketToServiceRecord(uuid)
                session.socket=fallback
                fallback.connect()
            }
            if(session.command("HELLO|"+key)!="PIXUBI/2"){session.close();return Exchange("Невірний пароль або прошивка Bridge 2")}
            val caps=session.command("CAPS");session.frames=caps=="FRAMES/1";session.twin=caps=="STATE/2"
            session.color=session.frames&&session.command("DISPLAY")=="COLOR/1"
            session.geometry=session.color&&session.command("GEOMETRY")=="GEOM/1"
            session.cache=if(session.color)when(session.command("CACHECAP")){"CACHE/2"->2;"CACHE/1"->1;else->0} else 0
            if(session.color)session.sdHq.negotiate(session::command)
            session.savedPack=null
            session.pendingPack=null
            session.cacheSlot=0
            session.cacheId=""
        }
        val vibration=if(session.vibrationSupported!=false){
            val value=vibrationFrom(session.command("VIBRATION"))
            session.vibrationSupported=value!=null
            value?:0
        }else 0
        if(data==null)return if(session.command("PING")=="OK")Exchange("Підключено Bluetooth · створи роботика",session.frames,vibration,session.color,session.geometry) else throw IOException("Ping failed")
        val order=listOf("series","tier","level","energy","hp","mood","action","face","view","x","speech")+(if(session.twin)listOf("weather","temp","night","season","accent","gear","outfit") else emptyList())
        val frame="SYNC|"+order.joinToString("|"){data[it].orEmpty().replace('|',' ').replace('\n',' ').replace('\r',' ')}
        if(session.command(frame)!="OK")throw IOException("Sync failed")
        // Readiness belongs to the current series/tier, never just the connection.
        // Re-check on every state exchange so a bad/missing pack can fall back.
        if(session.sdHq.refresh(session::command)){
            if(session.pendingPack!=null&&session.command("CACHEABORT2")!="OK")throw IOException("Cache abort")
            if(session.lastSent!=null&&session.command(if(session.color)"CLEARCOLOR" else "CLEARFRAME")!="OK")throw IOException("Clear failed")
            session.lastSent=null;session.pendingPack=null;session.savedPack=null;session.cacheSlot=0
            return Exchange("Підключено Bluetooth · роботик із SD · 240 × 240",session.frames,vibration,session.color,session.geometry,sdHq=true)
        }
        val compatibleImage=image?.takeIf{session.geometry||it.size!=ColorFrameCodec.SIZE||it[ColorFrameCodec.SIZE-4]!=0x50.toByte()}
        var graphicsWarning=""
        try{
        if(vibration==0&&session.color&&compatibleImage!=null&&compatibleImage.size==ColorFrameCodec.SIZE&&!compatibleImage.contentEquals(session.lastSent)){
            for(i in 0..15){
                if(session.command("CF|"+i+"|"+OledFrameCodec.hex(compatibleImage,i*192,(i+1)*192))!="OK")throw IOException("Color frame failed")
            }
            session.lastSent=compatibleImage
        }else if(vibration==0&&session.frames&&!session.color&&compatibleImage!=null&&compatibleImage.size==OledFrameCodec.SIZE&&!compatibleImage.contentEquals(session.lastSent)){
            for(i in 0..3){
                if(session.command("FRAME|"+i+"|"+OledFrameCodec.hex(compatibleImage,i*192,(i+1)*192))!="OK")throw IOException("Frame failed")
            }
            session.lastSent=compatibleImage
        }else if(session.frames&&compatibleImage==null&&session.lastSent!=null){
            if(session.command(if(session.color)"CLEARCOLOR" else "CLEARFRAME")!="OK")throw IOException("Clear failed")
            session.lastSent=null
        }
        // A single cache slot per exchange: live images always have priority.
        val pack=animationPack
        if(vibration==0&&pack!=null&&pack.size==8&&pack!==session.savedPack&&(session.geometry||pack.all{it[ColorFrameCodec.SIZE-4]!=0x50.toByte()})){
            if(session.cache==2){
                if(pack!==session.pendingPack){
                    val crc=java.util.zip.CRC32()
                    pack.forEach{crc.update(it)}
                    val id=crc.value.toString(16).padStart(8,'0')
                    if(session.command("CACHEID")==id){
                        session.savedPack=pack
                        session.pendingPack=null
                    }else{
                        if(session.command("CACHEBEGIN2|"+id)!="OK")throw IOException("Cache begin")
                        session.pendingPack=pack
                        session.cacheSlot=0
                        session.cacheId=id
                    }
                }
                if(session.pendingPack===pack){
                    val bytes=pack[session.cacheSlot]
                    for(i in 0..15)if(session.command("AC|"+i+"|"+OledFrameCodec.hex(bytes,i*192,(i+1)*192))!="OK")throw IOException("Cache frame")
                    if(session.command("CACHEADD2|"+session.cacheSlot)!="OK")throw IOException("Cache slot")
                    session.cacheSlot++
                    if(session.cacheSlot==8){
                        if(session.command("CACHECOMMIT2")!="OK")throw IOException("Cache commit")
                        session.savedPack=pack
                        session.pendingPack=null
                    }
                }
            }else if(session.cache==1){
                // Legacy firmware only understands the four walking poses.
                if(session.command("CACHEBEGIN")!="OK")throw IOException("Cache begin")
                for((slot,bytes) in pack.take(4).withIndex()){
                    for(i in 0..15)if(session.command("CF|"+i+"|"+OledFrameCodec.hex(bytes,i*192,(i+1)*192))!="OK")throw IOException("Cache frame")
                    if(session.command("CACHESLOT|"+slot)!="OK")throw IOException("Cache slot")
                }
                if(session.command("CACHECOMMIT")!="OK")throw IOException("Cache commit")
                session.savedPack=pack
                session.lastSent=null
            }
        }
        }catch(e:IOException){
            // A rejected graphics command must not invalidate a healthy control channel.
            val stage=session.stage
            if(e.message=="Timeout"||e.message=="Disconnected")throw e
            session.lastSent=null
            session.pendingPack=null
            session.cacheSlot=0
            graphicsWarning=" · графіка: "+stage
            if(stage.startsWith("CACHE")||stage=="AC")session.cache=0
            if(session.command("PING")!="OK")throw e
        }
        return Exchange("Підключено Bluetooth · "+(if(session.color) "кольоровий IPS"+(if(session.cache==2&&session.pendingPack!=null)" · кеш ${session.cacheSlot}/8" else if(session.cache==2&&session.savedPack!=null)" · вигляд збережено" else "") else if(session.frames)"живі моделі OLED" else "локальні моделі ESP")+graphicsWarning,session.frames,vibration,session.color,session.geometry)
    }
    private class WifiSession{
        var frames:Boolean?=null
        var color=false
        var geometry=false
        var vibrationSupported:Boolean?=null
        var lastSent:ByteArray?=null
        fun reset(){frames=null;color=false;geometry=false;vibrationSupported=null;lastSent=null}
    }
    @Suppress("DEPRECATION")
    private fun exchange(session:WifiSession,data:Map<String,String>?,image:ByteArray?):Exchange{
        val cm=app.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val network=cm.allNetworks.firstOrNull{cm.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)==true}
            ?:run{session.reset();return Exchange("Під'єднайся до Wi-Fi PIXUBI-Connect")}
        fun request(path:String,body:String?=null):String{
            val c=network.openConnection(URL("http://192.168.4.1"+path)) as HttpURLConnection
            try{
                c.connectTimeout=1200;c.readTimeout=1200;c.instanceFollowRedirects=false;c.useCaches=false
                if(body!=null){
                    c.requestMethod="POST";c.doOutput=true
                    c.setRequestProperty("Content-Type","application/x-www-form-urlencoded; charset=UTF-8")
                    val bytes=body.toByteArray(Charsets.UTF_8);c.setFixedLengthStreamingMode(bytes.size)
                    c.outputStream.use{it.write(bytes)}
                }
                if(c.responseCode!=200)return ""
                return c.inputStream.bufferedReader().use{it.readLine()?.trim().orEmpty()}
            }finally{c.disconnect()}
        }
        if(request("/api/info")!="PIXUBI/1"){session.reset();return Exchange("ESP32 не розпізнано")}
        if(session.frames==null){session.frames=request("/api/caps")=="FRAMES/1";session.color=session.frames==true&&request("/api/display")=="COLOR/1";session.geometry=session.color&&request("/api/geometry")=="GEOM/1"}
        val supported=session.frames==true
        val vibration=if(session.vibrationSupported!=false){
            val value=vibrationFrom(request("/api/vibration"))
            session.vibrationSupported=value!=null
            value?:0
        }else 0
        if(data==null)return Exchange("Підключено · створи роботика",supported,vibration,session.color,session.geometry)
        val body=data.entries.joinToString("&"){URLEncoder.encode(it.key,"UTF-8")+"="+URLEncoder.encode(it.value,"UTF-8")}
        if(request("/api/sync",body)!="OK")throw IOException("Sync failed")
        if(vibration==0&&session.color&&image!=null&&image.size==ColorFrameCodec.SIZE&&!image.contentEquals(session.lastSent)){
            if(request("/api/color","frame="+OledFrameCodec.hex(image))!="OK")throw IOException("Color frame failed")
            session.lastSent=image
        }else if(vibration==0&&supported&&!session.color&&image!=null&&image.size==OledFrameCodec.SIZE&&!image.contentEquals(session.lastSent)){
            if(request("/api/frame","frame="+OledFrameCodec.hex(image))!="OK")throw IOException("Frame failed")
            session.lastSent=image
        }else if(supported&&image==null&&session.lastSent!=null){
            if(request(if(session.color)"/api/color" else "/api/frame","clear=1")!="OK")throw IOException("Clear failed")
            session.lastSent=null
        }
        return Exchange("Підключено Wi-Fi · "+(if(session.color)"кольоровий IPS" else if(supported)"живі моделі OLED" else "локальні моделі ESP"),supported,vibration,session.color,session.geometry)
    }
    private fun oledText(s:String):String{
        val map=mapOf('а' to "a",'б' to "b",'в' to "v",'г' to "h",'ґ' to "g",'д' to "d",'е' to "e",'є' to "ye",'ж' to "zh",'з' to "z",'и' to "y",'і' to "i",'ї' to "yi",'й' to "y",'к' to "k",'л' to "l",'м' to "m",'н' to "n",'о' to "o",'п' to "p",'р' to "r",'с' to "s",'т' to "t",'у' to "u",'ф' to "f",'х' to "kh",'ц' to "ts",'ч' to "ch",'ш' to "sh",'щ' to "shch",'ь' to "",'ю' to "yu",'я' to "ya")
        return s.lowercase().map{map[it]?:if(it.code in 32..126)it.toString() else " "}.joinToString("").take(42)
    }
}

@SuppressLint("MissingPermission")
@Composable internal fun Esp32Settings(bridge:Esp32Bridge){
    val context=LocalContext.current
    val foreground=LocalPixubiForeground.current
    var devices by remember{mutableStateOf(bridge.pairedDevices())}
    var found by remember{mutableStateOf(emptyList<Pair<String,String>>())}
    var note by remember{mutableStateOf("")}
    var showAll by remember{mutableStateOf(false)}
    var twinOpen by remember{mutableStateOf(false)}
    var previewOpen by remember{mutableStateOf(false)}
    fun scan(){
        found=emptyList()
        bridge.searchState(true)
        if(!bridge.startSearch()){bridge.searchState(false);note="Не вдалося почати пошук. Перевір Bluetooth та дозволи."}
        else note="Шукаю пристрої поблизу…"
    }
    val scanPermission=rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()){
        devices=bridge.pairedDevices()
        if(bridge.scanPermission())scan() else note="Потрібен дозвіл на пристрої поблизу."
    }
    DisposableEffect(context,bridge){
        val receiver=object:BroadcastReceiver(){
            override fun onReceive(c:Context?,intent:Intent?){
                when(intent?.action){
                    BluetoothDevice.ACTION_FOUND->{
                        @Suppress("DEPRECATION")
                        val d=intent.getParcelableExtra<BluetoothDevice>(BluetoothDevice.EXTRA_DEVICE)?:return
                        val name=runCatching{d.name}.getOrNull()?:intent.getStringExtra(BluetoothDevice.EXTRA_NAME)?: "Bluetooth"
                        if(name.startsWith("PIXUBI",true)||name.startsWith("ESP32",true)){
                            found=(found+(name to d.address)).distinctBy{it.second}
                        }
                    }
                    BluetoothDevice.ACTION_BOND_STATE_CHANGED->{
                        devices=bridge.pairedDevices()
                        if(devices.any{it.second==bridge.deviceAddress})note="Сполучено. Введи пароль з дисплея."
                    }
                    BluetoothAdapter.ACTION_DISCOVERY_FINISHED->{bridge.searchState(false);note=if(found.isEmpty())"PIXUBI не знайдено. Перезапусти ESP32 або відкрий Bluetooth Android." else "Пошук завершено."}
                }
            }
        }
        val filter=IntentFilter().apply{
            addAction(BluetoothDevice.ACTION_FOUND);addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED);addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
        }
        ContextCompat.registerReceiver(context,receiver,filter,ContextCompat.RECEIVER_EXPORTED)
        onDispose{bridge.stopSearch();bridge.searchState(false);context.unregisterReceiver(receiver)}
    }
    LaunchedEffect(bridge.searching){if(bridge.searching){delay(30000);bridge.stopSearch();bridge.searchState(false)}}
    LaunchedEffect(foreground){if(!foreground){bridge.stopSearch();bridge.searchState(false)}}
    var keyDraft by remember{mutableStateOf(bridge.pairingKey)}
    val permission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()){
        devices=bridge.pairedDevices()
    }
    LaunchedEffect(foreground,bridge.transport){if(foreground)devices=bridge.pairedDevices()}
    LaunchedEffect(devices,bridge.transport){
        val pix=devices.filter{it.first.startsWith("PIXUBI",true)}
        if(bridge.transport=="bluetooth"&&bridge.deviceAddress.isBlank()&&pix.size==1)bridge.chooseDevice(pix[0].second)
    }
    if(previewOpen&&!BuildConfig.PLAY_DISTRIBUTION){
        OutlinedButton(onClick={previewOpen=false},modifier=Modifier.fillMaxWidth()){Text("← Підключення ESP32")}
        EspDevPreview()
        return
    }
    if(twinOpen){
        OutlinedButton(onClick={twinOpen=false},modifier=Modifier.fillMaxWidth()){Text("← Підключення ESP32")}
        var dev by remember{mutableStateOf(WorldStorage.devMode(context))}
        fun readTwin():WorldPet?=WorldStorage.load(context)?.let{if(dev)WorldStorage.sandbox(it) else it}
        var pet by remember{mutableStateOf(readTwin())}
        Row(verticalAlignment=Alignment.CenterVertically){
            if(!BuildConfig.PLAY_DISTRIBUTION){
                Text("Режим розробника ESP",Modifier.weight(1f))
                Switch(dev,onCheckedChange={value->
                    WorldStorage.setDevMode(context,value);dev=WorldStorage.devMode(context)
                    bridge.clearPose();bridge.clearAnimationPack();pet=readTwin();bridge.updatePet(pet)
                })
            }
        }
        LaunchedEffect(foreground,dev){
            if(foreground)while(true){
                val current=readTwin()
                val next=current?.let{WorldRules.tick(it,System.currentTimeMillis())}?.let{if(dev)WorldStorage.sandbox(it) else it}
                if(next!=null&&next!=current)WorldStorage.save(context,next)
                pet=next
                delay(15000)
            }
        }
        pet?.let{p->key(dev){EspTwinPanel(p,bridge,onPurchase={price->
            val current=readTwin()
            if(current!=null&&(dev||current.coins>=price)){
                val next=if(dev)WorldStorage.sandbox(current) else current.copy(coins=current.coins-price)
                WorldStorage.save(context,next);pet=next;true
            }else false
        },onCare={i->
            val current=readTwin()
            if(current!=null&&current.mode==WorldMode.AWAKE&&current.mission==null){
                val cared=WorldRules.care(current,i)
                val next=if(dev)WorldStorage.sandbox(cared) else cared
                WorldStorage.save(context,next);pet=next
            }
        },onDevForm=if(dev){{series,tier->
            val current=readTwin()
            if(current!=null){
                val next=WorldStorage.sandbox(current.copy(series=series,xp=RobotProgress.requiredXp(tier.requiredLevel),wins=if(tier==RobotTier.OMEGA)10 else 0,expeditions=if(tier==RobotTier.OMEGA)10 else 0,equipment=RobotEquipment()))
                WorldStorage.save(context,next);pet=next
            }
        }}else null)}}?:Text("Спочатку створи роботика на базі.")
        return
    }
    OutlinedButton(onClick={bridge.stopSearch();bridge.searchState(false);twinOpen=true},modifier=Modifier.fillMaxWidth()){Text("Відкрити цифрового двійника")}
    if(!BuildConfig.PLAY_DISTRIBUTION)OutlinedButton(onClick={previewOpen=true},modifier=Modifier.fillMaxWidth()){Text("DEV · Емулятор 240 × 240 / Genesis")}
    Card(Modifier.fillMaxWidth()){
        Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
            Row(verticalAlignment=Alignment.CenterVertically){
                Column(Modifier.weight(1f)){
                    Text("Синхронізація ESP32",style=MaterialTheme.typography.titleMedium)
                    Text(bridge.status,style=MaterialTheme.typography.bodySmall)
                }
                Switch(checked=bridge.enabled,onCheckedChange={bridge.setSyncEnabled(it)})
            }
            HorizontalDivider()
            Text("Спосіб підключення")
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                FilterChip(selected=bridge.transport=="wifi",onClick={bridge.chooseTransport("wifi")},label={Text("Wi-Fi")})
                FilterChip(selected=bridge.transport=="bluetooth",onClick={
                    bridge.chooseTransport("bluetooth")
                    if(!bridge.bluetoothPermission()&&Build.VERSION.SDK_INT>=31)permission.launch(Manifest.permission.BLUETOOTH_CONNECT)
                },label={Text("Bluetooth")})
            }
            if(bridge.transport=="bluetooth"){
                Text("Проший новий Bridge для кольорових IPS або OLED моделей та датчика вібрації GPIO27; Bridge 2 теж підтримується. Спочатку сполучи PIXUBI-BT в налаштуваннях Android. Домашній Wi-Fi може залишатися активним.")
                if(!bridge.bluetoothPermission()&&Build.VERSION.SDK_INT>=31){
                    OutlinedButton(onClick={permission.launch(Manifest.permission.BLUETOOTH_CONNECT)}){Text("Дозволити Bluetooth")}
                }
                OutlinedButton(onClick={runCatching{context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))}},modifier=Modifier.fillMaxWidth()){Text("Відкрити Bluetooth")}
                OutlinedButton(onClick={devices=bridge.pairedDevices()},modifier=Modifier.fillMaxWidth()){Text("Оновити список пристроїв")}
                if(Build.VERSION.SDK_INT>=31){
                    OutlinedButton(onClick={
                        if(bridge.searching){bridge.stopSearch();bridge.searchState(false)}
                        else if(bridge.scanPermission())scan()
                        else scanPermission.launch(arrayOf(Manifest.permission.BLUETOOTH_CONNECT,Manifest.permission.BLUETOOTH_SCAN))
                    },modifier=Modifier.fillMaxWidth()){Text(if(bridge.searching)"Зупинити пошук" else "Знайти PIXUBI поблизу")}
                    if(note.isNotEmpty())Text(note,style=MaterialTheme.typography.bodySmall)
                    found.filter{candidate->devices.none{it.second==candidate.second}}.forEach{(name,address)->
                        OutlinedButton(onClick={bridge.chooseDevice(address);note=if(bridge.pair(address))"Підтвердь сполучення в Android." else "Не вдалося почати сполучення."},modifier=Modifier.fillMaxWidth()){Text("Сполучити $name · $address")}
                    }
                }
                val pixubiDevices=devices.filter{it.first.startsWith("PIXUBI",true)||it.first.startsWith("ESP32",true)||it.second==bridge.deviceAddress}
                if(pixubiDevices.isEmpty())Text("Сполучених PIXUBI-BT поки немає.")
                TextButton(onClick={showAll=!showAll}){Text(if(showAll)"Лише PIXUBI" else "Показати всі сполучені")}
                (if(showAll)devices else pixubiDevices).forEach{(name,address)->
                    FilterChip(selected=address==bridge.deviceAddress,onClick={bridge.stopSearch();bridge.searchState(false);bridge.chooseDevice(address)},label={Text("$name · $address")},modifier=Modifier.fillMaxWidth())
                }
                OutlinedTextField(value=keyDraft,onValueChange={keyDraft=it.take(32)},label={Text("Пароль з дисплея / Wi-Fi")},singleLine=true,visualTransformation=PasswordVisualTransformation(),modifier=Modifier.fillMaxWidth())
                OutlinedButton(onClick={bridge.savePairingKey(keyDraft)},enabled=keyDraft.trim().length>=8,modifier=Modifier.fillMaxWidth()){Text("Підтвердити пароль")}
                Text("Пароль зберігається лише до закриття гри.")
            }else{
                Text("Вибери Wi-Fi PIXUBI-Connect. Пароль з'явиться на дисплеї та у Serial Monitor після запуску.")
                OutlinedButton(onClick={runCatching{context.startActivity(Intent(Settings.ACTION_WIFI_SETTINGS))}},modifier=Modifier.fillMaxWidth()){Text("Відкрити Wi-Fi")}
                Text("Залишайся в мережі, навіть якщо Android повідомляє про відсутність інтернету.")
            }
            Text("Увімкни синхронізацію і повернись на базу.")
            Text("Датчик вібрації: VCC → 3V3, GND → GND, DO → GPIO27. "+when(bridge.vibrationPhase){1->"Трясе!";2->"Відновлюється";else->"Очікування"},style=MaterialTheme.typography.bodySmall)
            Text("IPS ST7789 / OLED: серія, еволюція, енергія, міцність, настрій, рухи та репліки. Працює локально, без сервера. Після виходу з гри дисплей продовжує локальну анімацію; прогрес зберігає телефон.",style=MaterialTheme.typography.bodySmall)
        }
    }
}
