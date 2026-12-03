package com.pixubi.game

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** Independent sandbox. Never passes a bridge or saves to the player's WorldStorage. */
@Composable internal fun EspDevPreview(){
    var imported by remember{mutableStateOf(true)}
    Row(horizontalArrangement=Arrangement.spacedBy(6.dp)){
        FilterChip(imported,{imported=true},label={Text("KAGE · Учень")})
        FilterChip(!imported,{imported=false},label={Text("Genesis")})
    }
    if(imported)KageSpritePreview() else GenesisDevPreview()
}

@Composable private fun GenesisDevPreview(){
    var series by remember{mutableStateOf(RobotSeries.CLASSIC)}
    var tier by remember{mutableStateOf(RobotTier.MK1)}
    var skin by remember{mutableStateOf(RobotSkin.CYAN)}
    var trait by remember{mutableStateOf(GenesisTrait.CALM)}
    val p=remember(series,tier,skin,trait){
        WorldStorage.sandbox(WorldPet(series,skin,"DEV-ESP",trait,
            xp=RobotProgress.requiredXp(tier.requiredLevel),
            wins=if(tier==RobotTier.OMEGA)10 else 0,
            expeditions=if(tier==RobotTier.OMEGA)10 else 0,
            last=System.currentTimeMillis()))
    }
    Text("GENESIS · вибір тестового робота",style=MaterialTheme.typography.titleMedium)
    RobotSeries.entries.chunked(2).forEach{row->
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp)){
            row.forEach{s->FilterChip(series==s,{series=s},label={Text(s.title)},modifier=Modifier.weight(1f))}
        }
    }
    Text(GenesisRules.vessel(series),style=MaterialTheme.typography.bodySmall)
    Text("Стадія еволюції")
    Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(4.dp)){
        RobotTier.entries.forEach{t->FilterChip(tier==t,{tier=t},label={Text(t.title)})}
    }
    Text("Колір")
    Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(4.dp)){
        RobotSkin.entries.forEach{s->FilterChip(skin==s,{skin=s},label={Text(s.name)})}
    }
    Text("Характер")
    Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(4.dp)){
        GenesisTrait.entries.forEach{t->FilterChip(trait==t,{trait=t},label={Text(t.title)})}
    }
    OutlinedButton(onClick={
        val g=GenesisRules.create(null);series=g.series;skin=g.skin;trait=g.trait;tier=RobotTier.MK1
    },modifier=Modifier.fillMaxWidth()){Text("Випадковий Genesis")}
    EspTwinPanel(p,bridge=null,previewOnly=true)
}
