package com.pixubi.game
import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

internal enum class TwinSlot(val title:String,val names:List<String>){
    HAT("Головні убори",listOf("Кепка","Шапка","Капюшон","Корона","Шолом","Панама")),
    FACE("Маски й окуляри",listOf("Окуляри","Візор","Маска ніндзі","Респіратор","Монокль","Неонові окуляри")),
    TOP("Одяг",listOf("Худі","Зимова куртка","Тактичний жилет","Плащ ніндзі","Дощовик","Бронекуртка","Футболка","Майка з принтом","Светр","Спортивна футболка","Світшот","Неонова куртка")),
    PANTS("Штани",listOf("Карго","Джинси","Тактичні","Зимові","Спортивні","Кіберпанк","Шорти","Рейдерські карго","Світлі джинси","Неонові штани")),
    SHOES("Взуття",listOf("Кеди","Берці","Кросівки","Зимові чоботи","Магнітні","Неонові")),
    EXTRA("Аксесуари",listOf("Шарф","Рюкзак","Навушники","Міні-дрон","Крила","Парасоля"))
}
internal object TwinWardrobe{
    private fun prefs(c:Context,preview:Boolean=false)=c.getSharedPreferences(if(preview)"pixubi_twin_wardrobe_preview" else if(WorldStorage.devMode(c))"pixubi_twin_wardrobe_dev" else "pixubi_twin_wardrobe",Context.MODE_PRIVATE)
    private fun key(p:WorldPet)=p.series.name+":"+p.name
    fun worn(c:Context,p:WorldPet,preview:Boolean=false):List<Int> = TwinSlot.entries.map{prefs(c,preview).getInt(key(p)+":"+it.name,0).coerceIn(0,it.names.size)}
    fun owned(c:Context,p:WorldPet,slot:TwinSlot,i:Int,preview:Boolean=false)=prefs(c,preview).getBoolean(key(p)+":"+slot.name+":"+i,false)
    fun wear(c:Context,p:WorldPet,slot:TwinSlot,i:Int,preview:Boolean=false){prefs(c,preview).edit().putInt(key(p)+":"+slot.name,i).apply()}
    fun unlock(c:Context,p:WorldPet,slot:TwinSlot,i:Int,preview:Boolean=false){prefs(c,preview).edit().putBoolean(key(p)+":"+slot.name+":"+i,true).putInt(key(p)+":"+slot.name,i).apply()}
    fun warmth(o:List<Int>):Int{
        fun item(i:Int)=o.getOrElse(i){0}
        return (if(item(0) in listOf(2,3))4 else 0)+(if(item(2) in listOf(2,5,6,9))5 else 0)+(if(item(3)==4)4 else 0)+(if(item(4)==4)3 else 0)+(if(item(5)==1)3 else 0)
    }
    fun price(i:Int)=35+i*15
    fun gear(p:WorldPet):Int=RobotSlot.entries.fold(0){mask,slot->if(p.equipment.equipped(slot)!=null)mask or (1 shl slot.ordinal) else mask}
    fun accent(p:WorldPet):Int=when(p.skin){
        RobotSkin.BLUE->0x247A;RobotSkin.GREEN->0x2D50;RobotSkin.RED->0xCA4B;RobotSkin.GOLD->0xE526;RobotSkin.PURPLE->0x9BBB;RobotSkin.GRAPHITE->0x7413;RobotSkin.PINK->0xDB35;RobotSkin.CYAN->0x26FE
    }
}
@Composable internal fun TwinShop(p:WorldPet,onPurchase:((Int)->Boolean)?,preview:Boolean=false,onChanged:()->Unit){
    val context=LocalContext.current
    val dev=preview||WorldStorage.devMode(context)
    var category by remember{mutableStateOf(TwinSlot.HAT)}
    var revision by remember{mutableIntStateOf(0)}
    val worn=remember(p.series,p.name,revision){TwinWardrobe.worn(context,p,preview)}
    Text("Магазин ESP · "+TwinSlot.entries.sumOf{it.names.size}+" речей",style=MaterialTheme.typography.titleMedium)
    Text(if(dev)"DEV · Усі речі безкоштовні · окремий гардероб" else "Монети бази: "+p.coins+" · Зимовий одяг зменшує озноб. Без бойових бонусів.")
    Text("Умовний захист від холоду: +"+TwinWardrobe.warmth(worn)+"°C")
    TwinSlot.entries.chunked(2).forEach{row->Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(4.dp)){row.forEach{s->FilterChip(category==s,{category=s},label={Text(s.title)},modifier=Modifier.weight(1f))}}}
    OutlinedButton(onClick={TwinWardrobe.wear(context,p,category,0,preview);revision++;onChanged()}){Text("Зняти")}
    category.names.forEachIndexed{index,name->
        val i=index+1
        val owned=remember(p.series,p.name,category,i,revision){TwinWardrobe.owned(context,p,category,i,preview)}
        val price=TwinWardrobe.price(i)
        OutlinedButton(modifier=Modifier.fillMaxWidth(),enabled=worn[category.ordinal]!=i&&(dev||owned||(onPurchase!=null&&p.coins>=price)),onClick={
            if(dev)TwinWardrobe.unlock(context,p,category,i,preview)
            else if(owned)TwinWardrobe.wear(context,p,category,i,preview)
            else if(onPurchase?.invoke(price)==true)TwinWardrobe.unlock(context,p,category,i)
            revision++;onChanged()
        }){if(category in listOf(TwinSlot.TOP,TwinSlot.PANTS,TwinSlot.SHOES)){TwinWardrobeIcon(category,i,Modifier.size(62.dp,50.dp));Spacer(Modifier.width(8.dp))};Text(name+" · "+if(worn[category.ordinal]==i)"одягнено" else if(owned)"одягнути" else if(dev)"безкоштовно · DEV" else "$price монет")}
    }
}
