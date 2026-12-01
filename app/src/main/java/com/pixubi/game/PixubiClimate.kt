package com.pixubi.game

import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.math.roundToInt

internal enum class ClimateSeason(val title:String){WINTER("Зима"),SPRING("Весна"),SUMMER("Літо"),AUTUMN("Осінь")}
internal enum class ClimateWeather(val title:String,val symbol:String){
    CLEAR("Ясно","☀"),CLOUD("Хмарно","☁"),FOG("Туман","🌫"),RAIN("Дощ","🌧"),SNOW("Сніг","❄"),STORM("Гроза","⛈")
}
internal data class ClimatePlace(val name:String,val lat:Double,val lon:Double)
internal data class ClimateReading(val temperature:Double,val code:Int,val wind:Double,val day:Boolean,val zone:String,val fetched:Long)
internal data class ClimateScene(val season:ClimateSeason,val night:Boolean,val reading:ClimateReading?=null,val place:String="",val stale:Boolean=false){
    val weather get()=reading?.let{ClimateRules.weather(it.code)}
    val wind get()=reading?.wind?:0.0
    val cold get()=(reading?.temperature?:100.0)<=0.0
    val hot get()=(reading?.temperature?:0.0)>=30.0
}
internal object ClimateRules{
    fun season(month:Int,southern:Boolean=false):ClimateSeason{
        val m=if(southern)(month+5)%12+1 else month
        return when(m){12,1,2->ClimateSeason.WINTER;3,4,5->ClimateSeason.SPRING;6,7,8->ClimateSeason.SUMMER;else->ClimateSeason.AUTUMN}
    }
    fun weather(code:Int)=when(code){
        0->ClimateWeather.CLEAR
        45,48->ClimateWeather.FOG
        71,73,75,77,85,86->ClimateWeather.SNOW
        95,96,99->ClimateWeather.STORM
        51,53,55,56,57,61,63,65,66,67,80,81,82->ClimateWeather.RAIN
        else->ClimateWeather.CLOUD
    }
    fun reaction(scene:ClimateScene,series:RobotSeries):String?=when{
        scene.weather==ClimateWeather.STORM->if(series==RobotSeries.KAGE)"Грім? Нарешті гідний суперник." else "Оце так! Мої запобіжники нервують."
        scene.hot->"Охолодження на максимум. Я ж не тостер!"
        scene.cold->"Обігрів увімкнено. Мікросхеми теж мерзнуть!"
        scene.weather==ClimateWeather.SNOW->"Білі пікселі падають просто з неба!"
        scene.weather==ClimateWeather.RAIN->if(series==RobotSeries.NEXUS)"Опади зафіксовано. Корпус перевірено." else "Сподіваюся, корпус водостійкий..."
        scene.weather==ClimateWeather.FOG->"Радар працює. А очі сьогодні у відпустці."
        scene.wind>=35->"Вітер сильний. Тримаю рівновагу."
        else->null
    }
}
private object ClimateStore{
    fun prefs(c:Context)=c.getSharedPreferences("pixubi_climate_v1",Context.MODE_PRIVATE)
    fun place(c:Context):ClimatePlace?{
        val p=prefs(c);val name=p.getString("name",null)?:return null
        return ClimatePlace(name,Double.fromBits(p.getLong("lat",0)),Double.fromBits(p.getLong("lon",0)))
    }
    fun select(c:Context,p:ClimatePlace){prefs(c).edit().putString("name",p.name).putLong("lat",p.lat.toBits()).putLong("lon",p.lon.toBits()).remove("cache").apply()}
    fun cache(c:Context,p:ClimatePlace):ClimateReading?=runCatching{
        val j=JSONObject(prefs(c).getString("cache","")!!)
        if(j.getDouble("lat")!=p.lat||j.getDouble("lon")!=p.lon)return null
        ClimateReading(j.getDouble("temp"),j.getInt("code"),j.getDouble("wind"),j.getBoolean("day"),j.getString("zone"),j.getLong("time"))
    }.getOrNull()
    fun save(c:Context,p:ClimatePlace,r:ClimateReading){
        if(place(c)!=p)return
        prefs(c).edit().putString("cache",JSONObject().put("lat",p.lat).put("lon",p.lon).put("temp",r.temperature).put("code",r.code).put("wind",r.wind).put("day",r.day).put("zone",r.zone).put("time",r.fetched).toString()).apply()
    }
}
private object ClimateApi{
    private fun json(url:String):JSONObject{
        val con=URL(url).openConnection() as HttpURLConnection
        try{
            con.connectTimeout=7000;con.readTimeout=7000;con.instanceFollowRedirects=false
            check(con.responseCode==200)
            return JSONObject(con.inputStream.bufferedReader().use{it.readText()})
        }finally{con.disconnect()}
    }
    fun search(query:String):List<ClimatePlace>{
        val q=URLEncoder.encode(query,"UTF-8")
        val results=json("https://geocoding-api.open-meteo.com/v1/search?name=$q&count=8&language=uk&format=json").optJSONArray("results")?:return emptyList()
        return (0 until results.length()).map{ i->
            val j=results.getJSONObject(i)
            ClimatePlace(listOf(j.getString("name"),j.optString("admin1"),j.optString("country")).filter{it.isNotBlank()}.distinct().joinToString(", "),j.getDouble("latitude"),j.getDouble("longitude"))
        }
    }
    fun fetch(p:ClimatePlace):ClimateReading{
        val j=json("https://api.open-meteo.com/v1/forecast?latitude=${p.lat}&longitude=${p.lon}&current=temperature_2m,weather_code,wind_speed_10m,is_day&timezone=auto")
        val r=j.getJSONObject("current")
        return ClimateReading(r.getDouble("temperature_2m"),r.getInt("weather_code"),r.getDouble("wind_speed_10m"),r.getInt("is_day")==1,j.getString("timezone"),System.currentTimeMillis())
    }
}
@Composable internal fun rememberClimate(foreground:Boolean):ClimateScene{
    val c=LocalContext.current.applicationContext
    val prefs=remember(c){ClimateStore.prefs(c)}
    val place=remember(c){ClimateStore.place(c)}
    val enabled=remember(c){prefs.getBoolean("enabled",false)&&!BuildConfig.PLAY_DISTRIBUTION}
    var reading by remember(place,enabled){mutableStateOf(if(enabled&&place!=null)ClimateStore.cache(c,place) else null)}
    var now by remember{mutableLongStateOf(System.currentTimeMillis())}
    LaunchedEffect(foreground){
        if(!foreground)return@LaunchedEffect
        while(true){now=System.currentTimeMillis();delay(30000)}
    }
    LaunchedEffect(foreground,place,enabled){
        if(!foreground||!enabled||place==null)return@LaunchedEffect
        while(true){
            val age=System.currentTimeMillis()-(reading?.fetched?:0L)
            if(age !in 0 until 900000L){
                try{val fresh=withContext(Dispatchers.IO){ClimateApi.fetch(place)};reading=fresh;ClimateStore.save(c,place,fresh)}
                catch(e:CancellationException){throw e}catch(_:Exception){}
            }
            delay(60000)
        }
    }
    val age=now-(reading?.fetched?:0L)
    val usable=reading?.takeIf{age in -30000L..10800000L}
    val zone=runCatching{ZoneId.of(usable?.zone?:ZoneId.systemDefault().id)}.getOrDefault(ZoneId.systemDefault())
    val date=ZonedDateTime.ofInstant(Instant.ofEpochMilli(now),zone)
    val night=if(usable!=null&&age in -30000L..1800000L)!usable.day else date.hour<6||date.hour>=20
    return ClimateScene(ClimateRules.season(date.monthValue,(place?.lat?:1.0)<0),night,usable,if(enabled)place?.name.orEmpty() else "",age>1800000L&&usable!=null)
}
@Composable internal fun ClimateSettings(){
    val c=LocalContext.current.applicationContext
    val prefs=remember(c){ClimateStore.prefs(c)}
    var enabled by remember{mutableStateOf(prefs.getBoolean("enabled",false))}
    var selected by remember{mutableStateOf(ClimateStore.place(c))}
    var query by remember{mutableStateOf("")}
    var results by remember{mutableStateOf(emptyList<ClimatePlace>())}
    var busy by remember{mutableStateOf(false)}
    var message by remember{mutableStateOf("")}
    val scope=rememberCoroutineScope()
    Card(Modifier.fillMaxWidth()){
        Column(Modifier.padding(14.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
            Text("Клімат PIXUBI",style=MaterialTheme.typography.titleMedium)
            Row(verticalAlignment=Alignment.CenterVertically){
                Text("Реальна погода",Modifier.weight(1f))
                Switch(enabled,{enabled=it;prefs.edit().putBoolean("enabled",it).apply()})
            }
            Text("Сезони та день/ніч працюють за календарем. GPS не потрібен.")
            if(enabled){
                Text("Місто: "+(selected?.name?:"не вибрано"))
                OutlinedTextField(query,{query=it.take(80)},label={Text("Назва міста / селища")},singleLine=true,modifier=Modifier.fillMaxWidth())
                OutlinedButton(enabled=!busy&&query.trim().length>=2,onClick={
                    val q=query.trim();busy=true;message="";results=emptyList()
                    scope.launch{
                        try{results=withContext(Dispatchers.IO){ClimateApi.search(q)};if(results.isEmpty())message="Нічого не знайдено. Спробуй іншу назву."}
                        catch(e:CancellationException){throw e}catch(_:Exception){message="Немає доступу до погодного сервісу."}
                        finally{busy=false}
                    }
                }){Text(if(busy)"Пошук…" else "Знайти місто")}
                results.forEach{p->OutlinedButton(onClick={ClimateStore.select(c,p);selected=p;results=emptyList();message="Місто збережено."},modifier=Modifier.fillMaxWidth()){Text(p.name)}}
                if(message.isNotBlank())Text(message)
                Text("Дані: Open-Meteo (open-meteo.com) · CC BY 4.0. Передаються лише назва для пошуку та координати вибраного міста.")
                Text("Оновлення приблизно кожні 15 хвилин у відкритій грі. Без інтернету — календар та останні дані до 3 годин.",style=MaterialTheme.typography.bodySmall)
            }
        }
    }
}
@Composable internal fun ClimateStatus(scene:ClimateScene){
    val r=scene.reading
    Text(buildString{
        append(scene.season.title);append(if(scene.night)" · Ніч" else " · День")
        if(r!=null){append(" · ");append(scene.weather?.symbol);append(" ");append(r.temperature.roundToInt());append("°C");append(" · ");append(scene.weather?.title);append(" · ");append(r.wind.roundToInt());append(" км/год");if(scene.stale)append(" · кеш")}
        else if(scene.place.isNotBlank())append(" · немає свіжих даних")
    },style=MaterialTheme.typography.bodySmall)
    if(scene.place.isNotBlank())Text(scene.place+" · Open-Meteo",style=MaterialTheme.typography.labelSmall)
}
