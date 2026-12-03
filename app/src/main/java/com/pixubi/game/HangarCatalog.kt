package com.pixubi.game

/** Additive identity registry. No aliases overwrite the eight original save IDs. */
internal object HangarCatalog {
    val bindings get()=RobotSeries.entries.mapNotNull { series -> series.webId?.let { it to series } }.toMap()
    val tiers=RobotTier.entries.filter { it!=RobotTier.OMEGA }
    fun tierId(tier:RobotTier)=if(tier==RobotTier.OMEGA)"MK4" else tier.name
    fun info(series:RobotSeries):WorldSeriesInfo {
        require(series.webId!=null)
        val role=when(series) {
            RobotSeries.SAI->"Кіберніндзя · дуелянт"; RobotSeries.VIRA->"Кіберніндзя · снайперка"
            RobotSeries.SHUM->"Дрон · розвідник"; RobotSeries.SOVA->"Дрон · польова підтримка"
            RobotSeries.PLYUSHCH->"Симбіот · ближній бій"; RobotSeries.MAVKA->"Симбіотка · захисниця"
            RobotSeries.KARTO->"Дослідник · тактична розвідка"; RobotSeries.LIRA->"Дослідниця · аналітикиня"
            RobotSeries.KLIUCH->"Ремонтник · польовий технік"; RobotSeries.BAST->"Важкий захисник · танк"
            RobotSeries.ARKA->"Важка захисниця · контрудар"; RobotSeries.BIT->"Цифрова істота · аномалія"
            else->error("Not a web character")
        }
        val family=WorldCatalog.info(series.mechanics)
        return WorldSeriesInfo(role,"Чотири форми з ангара PIXUBI.","Ангар PIXUBI · ${series.title}",family.soundtrack)
    }
}
