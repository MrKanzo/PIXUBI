package com.pixubi.game

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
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
    private val adapter get()=app.getSystemService(BluetoothManager::class.java)?.adapter
    @SuppressLint("MissingPermission")
    fun pairedDevices():List<Pair<String,String>>{
        if(!bluetoothPermission())return emptyList()
        return runCatching{
            adapter?.bondedDevices.orEmpty().map{(it.name?:"Bluetooth") to it.address}
                .filter{it.first.startsWith("PIXUBI",ignoreCase=true)}.sortedBy{it.second}
        }.getOrDefault(emptyList())
    }
    private var pet:WorldPet?=WorldStorage.load(app)
    private data class Pose(val action:String,val face:String,val view:String,val x:Int,val speech:String)
    private var pose:Pose?=null
    fun setSyncEnabled(value:Boolean){
        enabled=value&&!BuildConfig.PLAY_DISTRIBUTION
        prefs.edit().putBoolean("enabled",enabled).apply()
        status=if(enabled)"Пошук ESP32…" else "Вимкнено"
    }
    fun updatePet(p:WorldPet?){pet=p}
    fun updatePose(p:WorldPet,action:RobotAction,face:RobotFace,view:RobotView,x:Float,speech:String?){
        pet=p
        pose=Pose(action.name,face.name,view.name,(x*100).toInt().coerceIn(0,100),speech.orEmpty())
    }
    fun clearPose(){pose=null}
    private fun payload():Map<String,String>?{
        val p=pet?:return null
        val a=pose
        return linkedMapOf("series" to p.series.name,"tier" to p.tier.name,"level" to p.level.toString(),
            "energy" to p.energy.toString(),"hp" to p.integrity.toString(),"mood" to p.mood.toString(),
            "action" to (a?.action?:if(p.mode!=WorldMode.AWAKE)"SLEEP" else p.mission?.task?.action?.name?:"IDLE"),
            "face" to (a?.face?:if(p.mode!=WorldMode.AWAKE)"SLEEP" else if(p.mood<25)"SAD" else "NEUTRAL"),
            "view" to (a?.view?:"FRONT"),"x" to (a?.x?:50).toString(),
            "speech" to oledText(a?.speech.orEmpty()))
    }
    suspend fun runSync(){
        val mode=transport
        val address=deviceAddress
        val key=pairingKey
        val session=BluetoothSession()
        try{
            while(enabled){
                val data=payload()
                val result=withContext(Dispatchers.IO){
                    try{
                        if(mode=="bluetooth")bluetoothExchange(session,address,key,data) else exchange(data)
                    }catch(e:CancellationException){throw e}catch(_:Exception){
                        session.close()
                        if(mode=="bluetooth")"Немає Bluetooth-зв'язку · перевір сполучення та пароль"
                        else "Немає зв'язку · перевір Wi-Fi та прошивку"
                    }
                }
                if(enabled)status=result
                delay(if(result.startsWith("Підключено"))650L else 2500L)
            }
        }finally{session.close()}
    }
    private class BluetoothSession{
        var socket:BluetoothSocket?=null
        fun close(){runCatching{socket?.close()};socket=null}
        fun command(line:String):String{
            val s=socket?:throw IOException("No socket")
            s.outputStream.write((line+"\n").toByteArray(Charsets.UTF_8))
            s.outputStream.flush()
            val input=s.inputStream
            val result=StringBuilder()
            val end=SystemClock.elapsedRealtime()+2000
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
    private fun bluetoothExchange(session:BluetoothSession,address:String,key:String,data:Map<String,String>?):String{
        if(!bluetoothPermission())return "Дозволь доступ до пристроїв поблизу"
        val a=adapter?:return "Bluetooth недоступний"
        if(!a.isEnabled){session.close();return "Увімкни Bluetooth"}
        if(address.isBlank())return "Вибери сполучений PIXUBI-BT"
        if(key.length<8)return "Введи пароль з OLED"
        if(session.socket==null){
            val device=a.bondedDevices.firstOrNull{it.address==address}?:return "Спочатку сполучи PIXUBI-BT в Android"
            val s=device.createRfcommSocketToServiceRecord(UUID.fromString("00001101-0000-1000-8000-00805F9B34FB"))
            session.socket=s
            s.connect()
            if(session.command("HELLO|"+key)!="PIXUBI/2"){session.close();return "Невірний пароль або прошивка Bridge 2"}
        }
        if(data==null)return if(session.command("PING")=="OK")"Підключено Bluetooth · створи роботика" else throw IOException("Ping failed")
        val order=listOf("series","tier","level","energy","hp","mood","action","face","view","x","speech")
        val frame="SYNC|"+order.joinToString("|"){data[it].orEmpty().replace('|',' ').replace('\n',' ').replace('\r',' ')}
        if(session.command(frame)!="OK")throw IOException("Sync failed")
        return "Підключено Bluetooth · синхронізація активна"
    }
    @Suppress("DEPRECATION")
    private fun exchange(data:Map<String,String>?):String{
        val cm=app.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val network=cm.allNetworks.firstOrNull{cm.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)==true}
            ?:return "Під'єднайся до Wi-Fi PIXUBI-Connect"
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
                return c.inputStream.use{input->
                    val buffer=ByteArray(64);val n=input.read(buffer)
                    if(n>0)String(buffer,0,n,Charsets.UTF_8).trim() else ""
                }
            }finally{c.disconnect()}
        }
        if(request("/api/info")!="PIXUBI/1")return "ESP32 не розпізнано · потрібна прошивка Bridge 1"
        if(data==null)return "Підключено · створи роботика"
        val body=data.entries.joinToString("&"){URLEncoder.encode(it.key,"UTF-8")+"="+URLEncoder.encode(it.value,"UTF-8")}
        return if(request("/api/sync",body)=="OK")"Підключено · синхронізація активна" else "ESP32 не прийняла стан"
    }
    private fun oledText(s:String):String{
        val map=mapOf('а' to "a",'б' to "b",'в' to "v",'г' to "h",'ґ' to "g",'д' to "d",'е' to "e",'є' to "ye",'ж' to "zh",'з' to "z",'и' to "y",'і' to "i",'ї' to "yi",'й' to "y",'к' to "k",'л' to "l",'м' to "m",'н' to "n",'о' to "o",'п' to "p",'р' to "r",'с' to "s",'т' to "t",'у' to "u",'ф' to "f",'х' to "kh",'ц' to "ts",'ч' to "ch",'ш' to "sh",'щ' to "shch",'ь' to "",'ю' to "yu",'я' to "ya")
        return s.lowercase().map{map[it]?:if(it.code in 32..126)it.toString() else " "}.joinToString("").take(42)
    }
}

@Composable internal fun Esp32Settings(bridge:Esp32Bridge){
    val context=LocalContext.current
    val foreground=LocalPixubiForeground.current
    var devices by remember{mutableStateOf(bridge.pairedDevices())}
    var keyDraft by remember{mutableStateOf(bridge.pairingKey)}
    val permission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()){
        devices=bridge.pairedDevices()
    }
    LaunchedEffect(foreground,bridge.transport){if(foreground)devices=bridge.pairedDevices()}
    Card(Modifier.fillMaxWidth()){
        Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
            Row(verticalAlignment=Alignment.CenterVertically){
                Column(Modifier.weight(1f)){
                    Text("Синхронізація OLED",style=MaterialTheme.typography.titleMedium)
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
                Text("Проший Bridge 2, сполучи PIXUBI-BT в налаштуваннях Android. Домашній Wi-Fi може залишатися активним.")
                if(!bridge.bluetoothPermission()&&Build.VERSION.SDK_INT>=31){
                    OutlinedButton(onClick={permission.launch(Manifest.permission.BLUETOOTH_CONNECT)}){Text("Дозволити Bluetooth")}
                }
                OutlinedButton(onClick={runCatching{context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))}},modifier=Modifier.fillMaxWidth()){Text("Відкрити Bluetooth")}
                OutlinedButton(onClick={devices=bridge.pairedDevices()},modifier=Modifier.fillMaxWidth()){Text("Оновити список пристроїв")}
                if(devices.isEmpty())Text("Сполучених PIXUBI-BT поки немає.")
                devices.forEach{(name,address)->
                    FilterChip(selected=address==bridge.deviceAddress,onClick={bridge.chooseDevice(address)},label={Text("$name · $address")},modifier=Modifier.fillMaxWidth())
                }
                OutlinedTextField(value=keyDraft,onValueChange={keyDraft=it.take(32)},label={Text("Пароль з OLED / Wi-Fi")},singleLine=true,visualTransformation=PasswordVisualTransformation(),modifier=Modifier.fillMaxWidth())
                OutlinedButton(onClick={bridge.savePairingKey(keyDraft)},enabled=keyDraft.trim().length>=8,modifier=Modifier.fillMaxWidth()){Text("Підтвердити пароль")}
                Text("Пароль зберігається лише до закриття гри.")
            }else{
                Text("Вибери Wi-Fi PIXUBI-Connect. Пароль з'явиться на OLED та у Serial Monitor після запуску.")
                OutlinedButton(onClick={runCatching{context.startActivity(Intent(Settings.ACTION_WIFI_SETTINGS))}},modifier=Modifier.fillMaxWidth()){Text("Відкрити Wi-Fi")}
                Text("Залишайся в мережі, навіть якщо Android повідомляє про відсутність інтернету.")
            }
            Text("Увімкни синхронізацію і повернись на базу.")
            Text("OLED: серія, еволюція, енергія, міцність, настрій, рухи та репліки. Працює локально, без сервера. Після виходу з гри дисплей продовжує локальну анімацію; прогрес зберігає телефон.",style=MaterialTheme.typography.bodySmall)
        }
    }
}
