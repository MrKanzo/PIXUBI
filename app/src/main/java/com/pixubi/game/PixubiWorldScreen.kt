package com.pixubi.game
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

@Composable
internal fun PixubiWorldScreen(onSettings:()->Unit,onSeries:(RobotSeries)->Unit,onSound:(PixubiSound)->Unit,onMusicScene:(MusicScene)->Unit={},esp32:Esp32Bridge?=null){
    val context=LocalContext.current
    val devMode=WorldStorage.devMode(context)
    var pet by remember(context,devMode){mutableStateOf(WorldStorage.load(context)?.let{if(devMode)WorldStorage.sandbox(it) else it})}
    var page by rememberSaveable{mutableStateOf("home")}
    var returnTo by rememberSaveable{mutableStateOf<String?>(null)}
    var guideProgress by remember(context){mutableStateOf(GuideStore.load(context))}
    var guideOpen by remember{mutableStateOf(false)}
    fun updateGuide(next:GuideProgress){guideProgress=next;GuideStore.save(context,next)}
    var tab by remember{mutableStateOf<RobotSlot?>(null)}
    var building by remember{mutableStateOf<BaseBuilding?>(null)}
    var category by remember{mutableStateOf<WorldCategory?>(null)}
    var now by remember{mutableLongStateOf(System.currentTimeMillis())}
    var careAnimation by remember{mutableStateOf<RobotAction?>(null)}
    var careEvent by remember{mutableIntStateOf(0)}
    var fx by remember{mutableStateOf(WorldFx.NONE)}
    var fxEvent by remember{mutableIntStateOf(0)}
    fun effect(next:WorldFx){fx=next;fxEvent++}
    var archiveSeries by remember{mutableStateOf(RobotSeries.CLASSIC)}
    var archiveTier by remember{mutableStateOf(RobotTier.MK1)}
    var profileName by remember{mutableStateOf(WorldProfile.load(context))}
    fun save(input:WorldPet){val p=if(devMode)WorldStorage.sandbox(input) else input;val before=pet;WorldStorage.save(context,p);pet=p;onSeries(p.series);if(before!=null&&p.tier!=before.tier){effect(WorldFx.EVOLVE);onSound(PixubiSound.HAPPY)}}
    val foreground=LocalPixubiForeground.current
    val climate=rememberClimate(foreground)
    SideEffect{esp32?.updateClimate(climate)}
    LaunchedEffect(Unit){pet?.let{save(WorldRules.tick(it,System.currentTimeMillis()))}}
    LaunchedEffect(foreground,pet?.mission?.until,pet?.mode,pet?.adventure?.battle!=null){
        if(!foreground)return@LaunchedEffect
        while(true){
            val time=System.currentTimeMillis()
            if(pet?.mission!=null)now=time
            pet?.let{val q=WorldRules.tick(it,time);if(q!=it)save(q)}
            delay(if(pet?.mission!=null)1000L else 15000L)
        }
    }
    LaunchedEffect(careEvent){if(careAnimation!=null){delay(1600);careAnimation=null}}
    BackHandler(enabled=page!="home"||building!=null){if(building!=null)building=null else if(page=="construction")page="shop" else page="home"}
    val p=pet
    SideEffect{esp32?.updatePet(p)}
    val musicScene=when{p?.adventure?.battle!=null->MusicScene.BATTLE;page=="adventure"&&p!=null->MusicScene.EXPEDITION;else->MusicScene.BASE}
    LaunchedEffect(musicScene){onMusicScene(musicScene)}
    if(p==null){
        GenesisLab(onBack=onSettings,onAdopt={ newborn->
            if(WorldStorage.load(context)==null){
                WorldRules.adoptGenesis(newborn,System.currentTimeMillis())?.let{
                    save(it)
                    if(!guideProgress.dismissed&&!guideProgress.finished)guideOpen=true
                    GenesisStorage.save(context,null,world=true)
                    onSound(PixubiSound.HAPPY)
                }
            }
        },world=true,onSound=onSound)
        return
    }
    if(guideOpen)PixubiGuide(guideProgress,onProgress={updateGuide(it)},onClose={guideOpen=false},onOpen={destination->
        guideOpen=false
        if(p.adventure.battle==null){page=destination;tab=null;category=null}
    },initialLesson=when{p.adventure.battle!=null->GuideLesson.BATTLE;page=="adventure"->GuideLesson.MAP;else->null})
    LaunchedEffect(p.adventure.pos,p.adventure.battle,p.adventure.contact,returnTo){
        if(returnTo!=null&&p.adventure.pos==AdventureRules.base&&p.adventure.battle==null&&p.adventure.contact==null){page=returnTo!!;returnTo=null}
    }
    fun requestReturn(){returnTo=page;building=null;page="adventure"}
    val speechPrefs=remember(context){context.getSharedPreferences("pixubi_speech",android.content.Context.MODE_PRIVATE)}
    var speechEnabled by remember{mutableStateOf(speechPrefs.getBoolean("enabled",true))}
    fun toggleSpeech(){speechEnabled=!speechEnabled;speechPrefs.edit().putBoolean("enabled",speechEnabled).apply()}
    val speechPage=when{p.adventure.contact!=null->"contact";p.adventure.battle!=null->"battle";else->page}
    val speech=rememberRobotSpeech(p,speechPage,foreground,speechEnabled,careEvent)
    if(page=="adventure"||p.adventure.battle!=null||p.adventure.contact!=null){
        AdventureScreen(p,onChange={save(it)},onBack={returnTo=null;page="home"},onSound=onSound,onGuide={guideOpen=true},returnHome=returnTo!=null,speech=speech.line,speechEnabled=speechEnabled,onSpeechToggle={toggleSpeech()})
        return
    }
    val action=when{p.mode!=WorldMode.AWAKE->RobotAction.SLEEP;p.mission!=null->p.mission.task.action;else->careAnimation?:RobotAction.IDLE}
    val period=WorldMotion.period(p.series,RobotAction.IDLE)
    val phase by rememberGamePhase(period,RenderBudget.SCENERY_FPS,enabled=page=="archive")
    val screenScroll=rememberScrollState()
    LaunchedEffect(page){screenScroll.scrollTo(0)}
    Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(screenScroll).padding(14.dp),
        verticalArrangement=Arrangement.spacedBy(6.dp)){
        Row(verticalAlignment=Alignment.CenterVertically){
            Text("PIXUBI · WORLD",Modifier.weight(1f),style=MaterialTheme.typography.titleLarge)
            TextButton(onClick={toggleSpeech()},contentPadding=PaddingValues(horizontal=4.dp)){Text(if(speechEnabled)"💬" else "◌")}
            TextButton(onClick={guideOpen=true}){Text("Академія")}
            OutlinedButton(onClick=onSettings){Text("⚙")}
        }
            val prog=RobotProgress(p.xp)
            Text(if(p.name.equals(p.series.title,true))p.name else "${p.name} · ${p.series.title}",style=MaterialTheme.typography.titleMedium)
            Text("${p.tier.title} · Рів. ${p.level} · 🪙 ${p.coins}"+if(page=="home")" · ${p.trait.title}" else "",style=MaterialTheme.typography.bodyMedium)
            LinearProgressIndicator(progress={prog.fraction},modifier=Modifier.fillMaxWidth())
            Text(if(prog.remaining==0)"Максимальний рівень · OMEGA: 10 перемог і 10 експедицій" else "${p.xp} XP · До рівня ${prog.remaining} XP",style=MaterialTheme.typography.bodySmall)
            val navigation=listOf(listOf("home" to "База","missions" to "Місії","adventure" to "Експедиція","shop" to "Магазин"),
                listOf("inventory" to "Інвентар","stats" to "Розвиток","archive" to "Архів","profile" to "Профіль"))
            navigation.forEach{group->Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(4.dp)){
                group.forEach{(id,label)->val active=page==id||(id=="shop"&&page=="construction");Card(onClick={page=id;building=null;if(id=="archive"){archiveSeries=p.series;archiveTier=p.tier}},modifier=Modifier.weight(1f),colors=CardDefaults.cardColors(containerColor=if(active)androidx.compose.ui.graphics.Color(0xFF244959) else androidx.compose.ui.graphics.Color(0xFF1B293C))){
                    Column(Modifier.fillMaxWidth().padding(vertical=5.dp),horizontalAlignment=Alignment.CenterHorizontally){PixubiGlyph(id,active);Text(label,style=MaterialTheme.typography.labelSmall,maxLines=1)}
                }}
            }}
            if(page!="home"&&page!="twin"&&!(page=="missions"&&p.mission!=null)&&speechEnabled)ComicPortrait(p,speech.line)
            if(page=="shop"||page=="construction"){
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp)){
                    FilterChip(page=="shop",{page="shop"},label={Text("Предмети")},modifier=Modifier.weight(1f))
                    FilterChip(page=="construction",{page="construction"},label={Text("Будівлі")},modifier=Modifier.weight(1f))
                }
            }
            if(page=="twin"){
                EspTwinPanel(p,esp32,climate=climate,onPurchase={price->if(p.coins>=price){save(p.copy(coins=p.coins-price));true}else false},onCare={i->save(WorldRules.care(p,i));onSound(PixubiSound.HAPPY)})
                OutlinedButton(onClick={page="home"},modifier=Modifier.fillMaxWidth()){Text("← До основної бази")}
            }else if(page=="home"){
                if(!guideProgress.finished&&!guideProgress.dismissed)Card(Modifier.fillMaxWidth()){
                    Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(5.dp)){
                        Text("Академія PIXUBI · ${guideProgress.completed.size}/${GuideLesson.entries.size}",style=MaterialTheme.typography.titleMedium)
                        Text("Наступний урок: ${guideProgress.next?.title.orEmpty()}")
                        Button(onClick={guideOpen=true}){Text("Продовжити навчання")}
                    }
                }
                Text(HabitatCatalog.of(p.series).title,style=MaterialTheme.typography.titleMedium)
                ClimateStatus(climate)
                val face=when{p.mode!=WorldMode.AWAKE->RobotFace.SLEEP;p.integrity<30||p.mood<25->RobotFace.SAD;action==RobotAction.ATTACK->RobotFace.ANGRY;p.mood>75->RobotFace.HAPPY;else->RobotFace.NEUTRAL}
                WorldShowcase(p,action,if(fx==WorldFx.CONTACT&&careAnimation!=null)RobotFace.HAPPY else face,fx,fxEvent,
                    Modifier.fillMaxWidth().height(320.dp),roam=true,onTap={
                        if(p.mode==WorldMode.AWAKE&&p.mission==null){
                            careAnimation=RobotAction.WAVE;careEvent++;effect(WorldFx.CONTACT);onSound(PixubiSound.TAP)
                        }
                    },speech=if(speechEnabled)speech.line else null,esp32=esp32,climate=climate,climateSpeech=speechEnabled)
                if(!BuildConfig.PLAY_DISTRIBUTION)OutlinedButton(onClick={page="twin"},modifier=Modifier.fillMaxWidth()){Text("⌁ ESP32 · цифровий двійник")}
                BaseLocationPanel(p,onReturn={requestReturn()},onWake={save(WorldRules.mode(p,WorldMode.AWAKE,System.currentTimeMillis()))})
                BaseDistrict(p,onOpen={building=it})
                WorldMeter("Енергія",p.energy);WorldMeter("Міцність",p.integrity);WorldMeter("Настрій",p.mood)
                Text(p.message,style=MaterialTheme.typography.bodyMedium)
                val m=p.mission
                if(m!=null){
                    Text("${m.task.title} · ${((m.until-now+999)/1000).coerceAtLeast(0)} с")
                    LinearProgressIndicator(progress={1f-((m.until-now).coerceAtLeast(0L).toFloat()/(m.task.seconds*1000f)).coerceIn(0f,1f)},modifier=Modifier.fillMaxWidth())
                }
                if(p.mode==WorldMode.AWAKE){
                    Text("Технічне обслуговування")
                    val extras=WorldSupply.entries.filter{!it.isAmmo&&p.stock(it)>0}
                    if(extras.isNotEmpty())Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)){
                        extras.forEach{kind->OutlinedButton(onClick={val q=WorldRules.useSupply(p,kind);save(q);if(q.stock(kind)<p.stock(kind)){careAnimation=if(kind.category==WorldCategory.ENERGY)RobotAction.CHARGE else RobotAction.WAVE;careEvent++;effect(when(kind.category){WorldCategory.ENERGY->WorldFx.CHARGE;WorldCategory.REPAIR->WorldFx.REPAIR;else->WorldFx.SYNC});onSound(PixubiSound.HAPPY)}},enabled=m==null){Text(kind.title+" "+p.stock(kind))}}
                    }
                    Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)){
                        listOf("Заряд ${p.cells}","Ремонт ${p.repair}","Синхронізація ${p.snacks}").forEachIndexed{i,label->
                            OutlinedButton(onClick={val q=WorldRules.care(p,i);save(q);if(q.xp!=p.xp||q.mood!=p.mood){careAnimation=if(i==0)RobotAction.CHARGE else RobotAction.WAVE;careEvent++;effect(when(i){0->WorldFx.CHARGE;1->WorldFx.REPAIR;else->WorldFx.SYNC});onSound(if(i==0)PixubiSound.HAPPY else PixubiSound.TAP)}},enabled=m==null){Text(label)}
                        }
                    }
                    Button(onClick={page="adventure"},modifier=Modifier.fillMaxWidth()){Text("🗺 Експедиція · дослідити світ")}
                    OutlinedButton(onClick={page="missions"},modifier=Modifier.fillMaxWidth()){Text("Відкрити центр місій")}
                    Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                        OutlinedButton(onClick={save(WorldRules.mode(p,WorldMode.SLEEP,System.currentTimeMillis()))},enabled=m==null){Text("Сон")}
                        OutlinedButton(onClick={save(WorldRules.mode(p,WorldMode.HIBERNATE,System.currentTimeMillis()))},enabled=m==null){Text("Сплячка")}
                    }
                }else Button(onClick={save(WorldRules.mode(p,WorldMode.AWAKE,System.currentTimeMillis()))}){Text("Розбудити")}
            }else if(page=="construction"){
                BaseConstructionShop(p,onBuy={save(BaseRules.buy(p,it))},onOpen={building=it})
            }else if(page=="missions"){
                Text("Центр місій",style=MaterialTheme.typography.titleLarge)
                Text(p.message)
                val m=p.mission
                if(m!=null){
                    Text("${m.task.title} · ${((m.until-now+999)/1000).coerceAtLeast(0)} с")
                    LinearProgressIndicator(progress={1f-((m.until-now).coerceAtLeast(0L).toFloat()/(m.task.seconds*1000f)).coerceIn(0f,1f)},modifier=Modifier.fillMaxWidth())
                    WorldShowcase(p,action,if(action==RobotAction.ATTACK)RobotFace.ANGRY else RobotFace.NEUTRAL,fx,fxEvent,Modifier.fillMaxWidth().height(265.dp),roam=true,speech=if(speechEnabled)speech.line else null)
                }
                val ammoCost=WorldGearCatalog.ammoCost(p.equipment)
                if(ammoCost.isNotEmpty())Text("Арена · "+ammoCost.entries.joinToString(" · "){(kind,n)->kind.title+" "+p.stock(kind)+"/"+n})
                WorldTask.entries.forEach{task->
                    Card(Modifier.fillMaxWidth()){Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(5.dp)){
                        Text(task.title,style=MaterialTheme.typography.titleMedium)
                        Text("${task.seconds} с · -${AdventureBalance.taskEnergy(p,task)} ⚡ · до ${task.xp} XP · ${task.coins} монет")
                        Button(onClick={save(WorldRules.start(p,task,System.currentTimeMillis()));onSound(PixubiSound.TAP)},
                            enabled=m==null&&p.mode==WorldMode.AWAKE&&p.energy>=AdventureBalance.taskEnergy(p,task)&&p.integrity>=20,modifier=Modifier.fillMaxWidth()){Text("Розпочати")}
                    }}
                }
            }else if(page=="archive"){
                Text("Архів серій · ${RobotSeries.entries.size} серій / ${RobotSeries.original.size*RobotTier.entries.size+HangarCatalog.bindings.size*HangarCatalog.tiers.size} форм",style=MaterialTheme.typography.titleLarge)
                Text("Твоя активована серія: ${p.series.title}. Інші серії доступні як довідник.")
                Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(5.dp)){
                    RobotSeries.entries.forEach{s->FilterChip(archiveSeries==s,{archiveSeries=s;archiveTier=RobotTier.MK1},label={Text(s.title)})}
                }
                val info=WorldCatalog.info(archiveSeries)
                Text(info.role,style=MaterialTheme.typography.titleMedium);Text(info.description);Text(info.origin)
                (if(archiveSeries.webId==null)RobotTier.entries else HangarCatalog.tiers).forEach{tier->
                    val unlocked=devMode||(archiveSeries==p.series&&WorldCatalog.unlocked(p,tier))
                    OutlinedButton(onClick={archiveTier=tier},enabled=unlocked||tier==RobotTier.MK1,modifier=Modifier.fillMaxWidth()){
                        Text(tier.title+" · рівень "+tier.requiredLevel+if(unlocked)" ✓" else if(tier==RobotTier.MK1)" · довідник" else " · заблоковано")
                    }
                }
                HabitatScene(archiveSeries,phase,Modifier.fillMaxWidth().height(250.dp)){
                    RobotPreview(RobotView.FRONT,RobotAction.IDLE,RobotFace.NEUTRAL,
                        RobotLoadout(if(archiveSeries==p.series)p.skin.accent else RobotSkin.CYAN.accent,RobotEquipment(),archiveTier,archiveSeries),phase,false,Modifier.fillMaxSize())
                }
                if(devMode) OutlinedButton(onClick={save(p.copy(series=archiveSeries,xp=RobotProgress.requiredXp(archiveTier.requiredLevel),wins=if(archiveTier==RobotTier.OMEGA)10 else 0,expeditions=if(archiveTier==RobotTier.OMEGA)10 else 0,equipment=RobotEquipment()));page="home"}){Text("DEV: обрати цю форму")}
                Text(HabitatCatalog.of(archiveSeries).title)
            }else if(page=="profile"){
                Text("Профіль оператора",style=MaterialTheme.typography.titleLarge)
                Row(verticalAlignment=Alignment.CenterVertically){Text("Діалоги роботів",Modifier.weight(1f));Switch(checked=speechEnabled,onCheckedChange={toggleSpeech()})}
                OutlinedButton(onClick={guideOpen=true}){Text("Академія · ${guideProgress.completed.size}/${GuideLesson.entries.size}")}
                TextButton(onClick={updateGuide(GuideProgress());guideOpen=true}){Text("Повторити навчання з початку")}
                OutlinedTextField(profileName,{profileName=it.take(24);WorldProfile.save(context,profileName)},label={Text("Ім’я оператора")},singleLine=true,modifier=Modifier.fillMaxWidth())
                Text("Активний роботик: ${p.name} · ${p.series.title}")
                Text("Характер: ${p.trait.title} · колір: ${p.skin.title}")
                Text("Рівень ${p.level} · ${p.xp} XP")
                Text("Перемоги: ${p.wins} · Експедиції: ${p.expeditions}")
                Text("Відкриті форми: ${p.tier.ordinal+1}/5 · Предмети: ${p.owned.size}")
                Text("Спеціалізація: "+p.skills.specialties.joinToString(", "){it.title}.ifBlank{"ще не визначена"})
                OutlinedButton(onClick={page="archive";archiveSeries=p.series;archiveTier=p.tier}){Text("Відкрити архів")}
                OutlinedButton(onClick={page="stats"}){Text("Характеристики")}
            }else if(page=="shop"||page=="inventory"){
                CompactMarket(p,inventory=page=="inventory",onChange={save(it)},onSound=onSound)
            }else{
                Text("Характеристики · ${p.tier.title}",style=MaterialTheme.typography.titleMedium)
                RobotStat.entries.forEach{stat->Row(Modifier.fillMaxWidth()){Text(stat.title,Modifier.weight(1f));Text(p.stats[stat].toString())}}
                Text("Еволюції")
                RobotTier.entries.forEach{tier->Text("${tier.title} · рівень ${tier.requiredLevel}"+if(p.tier==tier)" ✓" else "")}
                Text("OMEGA: 30 рівень · перемоги ${p.wins}/10 · експедиції ${p.expeditions}/10")
                Text("Навички")
                RobotSkill.entries.forEach{k->Text("${k.title} · ${p.skills.level(k)}/10");LinearProgressIndicator(progress={p.skills.fraction(k)},modifier=Modifier.fillMaxWidth())}
            }
        Spacer(Modifier.height(12.dp))
        building?.takeIf{it in p.buildings}?.let{kind->BaseBuildingDialog(p,kind,onChange={save(it)},onClose={building=null})}
    }
}
@Composable private fun WorldMeter(label:String,value:Int){
    Text("$label · $value%",style=MaterialTheme.typography.bodySmall)
    LinearProgressIndicator(progress={value/100f},modifier=Modifier.fillMaxWidth())
}

internal object WorldProfile{
    fun load(c:android.content.Context)=c.getSharedPreferences("pixubi_world_profile_v1",android.content.Context.MODE_PRIVATE).getString("operator","").orEmpty()
    fun save(c:android.content.Context,name:String){c.getSharedPreferences("pixubi_world_profile_v1",android.content.Context.MODE_PRIVATE).edit().putString("operator",name.take(24)).apply()}
}
