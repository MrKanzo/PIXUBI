package com.pixubi.game

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** New catalog entries use web portraits. Original series keep their existing renderers. */
@Composable internal fun HangarRobotPreview(view:RobotView, action:RobotAction, loadout:RobotLoadout,
    phase:Float, modifier:Modifier=Modifier) {
    val assets=LocalContext.current.assets
    val loader=remember(assets){HangarArtAssets(assets)}
    val pack=remember(loader){loader.loadPackage()}
    val id=requireNotNull(loadout.series.webId)
    val character=pack.character(id)
    val form=character.form(HangarCatalog.tierId(loadout.tier))
    val loaded by produceState<Pair<HangarForm,Map<String,ImageBitmap>>?>(null,form){
        value=withContext(Dispatchers.IO){
            form to (listOf(form.image)+form.flight).associateWith{loader.decode(pack,form,it).asImageBitmap()}
        }
    }
    val frames=loaded?.takeIf{it.first==form}?.second
    val motion=when(action){RobotAction.IDLE,RobotAction.SLEEP->"IDLE";RobotAction.WALK,RobotAction.RUN,RobotAction.HOVER,RobotAction.BIO_FLIGHT->"MOVE";else->"ATTACK"}
    val millis=(phase.coerceIn(0f,1f)*WorldMotion.period(loadout.series,action)).toLong()
    val path=form.framePath(motion,millis)
    val pose=HangarMotion.pose(character.motion,motion,millis)
    Canvas(modifier.semantics {
        contentDescription="HANGAR-GAME/$id/${form.tierId}"
        stateDescription=if(frames==null)"loading" else "$motion:$path"
    }){
        frames?.get(path)?.let { frame->
            val ratio=minOf(size.width*.78f/frame.width,size.height*.78f/frame.height)
            val width=(frame.width*ratio).roundToInt()
            val height=(frame.height*ratio).roundToInt()
            translate(pose.x*size.width,pose.y*size.height){
                rotate(pose.rotation){scale(pose.scaleX*(if(view==RobotView.LEFT)-1f else 1f),pose.scaleY){
                    drawImage(frame,dstOffset=IntOffset(((size.width-width)/2).roundToInt(),((size.height-height)/2).roundToInt()),
                        dstSize=IntSize(width,height),alpha=pose.alpha*(if(action==RobotAction.SLEEP).75f else 1f))
                }}
            }
        }
    }
}
