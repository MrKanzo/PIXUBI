package com.pixubi.game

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
        while(enabled){
            val data=payload()
            val result=withContext(Dispatchers.IO){
                try{exchange(data)}catch(e:CancellationException){throw e}catch(_:Exception){"Немає зв'язку · перевір Wi-Fi та прошивку"}
            }
            if(enabled)status=result
            delay(if(result.startsWith("Підключено"))650L else 2500L)
        }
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
            Text("1. Проший ESP32 прошивкою PIXUBI Bridge 1.")
            Text("2. Відкрий Wi-Fi Android і вибери PIXUBI-Connect. Пароль з'явиться на OLED та у Serial Monitor після запуску.")
            OutlinedButton(onClick={runCatching{context.startActivity(Intent(Settings.ACTION_WIFI_SETTINGS))}},modifier=Modifier.fillMaxWidth()){Text("Відкрити Wi-Fi")}
            Text("3. Залишайся в мережі, навіть якщо Android повідомляє про відсутність інтернету. Увімкни синхронізацію і повернись на базу.")
            Text("OLED: серія, еволюція, енергія, міцність, настрій, рухи та репліки. Працює локально, без сервера. Після виходу з гри дисплей продовжує локальну анімацію; прогрес зберігає телефон.",style=MaterialTheme.typography.bodySmall)
        }
    }
}
