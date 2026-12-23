package fr.vincent.monpoele.core

/** Une alarme expliquée, d'après la notice MCZ Minta Air 8 S1 (chapitre 14). */
data class AlarmHelp(
    val code: String,
    val title: String,
    val cause: String,
    val steps: List<String>,
    /** Que faire si l'alarme revient. */
    val ifItReturns: String,
)

private const val HOPPER = "Regarder s'il reste des granulés dans le réservoir."
private const val BRAZIER = "Poêle froid, vider entièrement le brasier et déboucher ses trous. Des granulés non brûlés peuvent exploser au rallumage."
private const val BRAZIER_SEAT = "Remettre le brasier bien à plat dans son logement."
private const val COOL_DOWN = "Laisser le poêle refroidir complètement."
private const val TECHNICIAN = "Appeler le service technique, sans relancer le poêle."

fun alarmHelp(code: String): AlarmHelp = when (code) {
    "A01" -> AlarmHelp(
        code, "Allumage raté", "Les granulés n'ont pas pris feu.",
        listOf(HOPPER, BRAZIER, BRAZIER_SEAT),
        "La bougie d'allumage est peut-être usée : appeler le service technique.",
    )
    "A02" -> AlarmHelp(
        code, "La flamme s'est éteinte", "Le feu s'est arrêté tout seul, le plus souvent faute de granulés.",
        listOf(HOPPER, BRAZIER, BRAZIER_SEAT),
        "Les granulés n'arrivent peut-être plus au brasier : appeler le service technique.",
    )
    "A03" -> AlarmHelp(
        code, "Réservoir de granulés trop chaud", "Le thermostat de sécurité a coupé le poêle.",
        listOf(COOL_DOWN, "Dégager les grilles d'air du poêle, et vérifier que le ventilateur souffle.", BRAZIER),
        TECHNICIAN,
    )
    "A04" -> AlarmHelp(
        code, "Fumées trop chaudes", "Trop de granulés brûlent à la fois, ou le brasier est encrassé.",
        listOf(COOL_DOWN, BRAZIER, "Réduire la quantité de granulés sur le poêle : menu Configurations, Recette pellets."),
        TECHNICIAN,
    )
    "A05" -> AlarmHelp(
        code, "Porte ouverte ou fumées mal évacuées", "Le poêle n'aspire plus assez d'air : une ouverture est mal fermée, ou le conduit est gêné.",
        listOf(
            "Fermer la porte du poêle à fond.",
            "Fermer le couvercle du réservoir. Aucun granulé ne doit coincer le joint : retirer ceux qui dépassent.",
            "Dehors, vérifier que rien ne bouche la sortie des fumées ni l'arrivée d'air (nid, feuilles, neige).",
            BRAZIER,
        ),
        "Faire contrôler le conduit et le pressostat avant de rallumer. En cas d'odeur de fumée, aérer et ne pas rallumer.",
    )
    "A08" -> AlarmHelp(
        code, "Extracteur de fumées en panne", "Le ventilateur qui évacue les fumées ne tourne pas normalement.",
        listOf(COOL_DOWN, BRAZIER), TECHNICIAN,
    )
    "A09" -> AlarmHelp(
        code, "Sonde de fumées en panne", "Le poêle ne sait plus mesurer la température des fumées.",
        listOf(COOL_DOWN, BRAZIER), TECHNICIAN,
    )
    "" -> AlarmHelp(
        code, "Poêle bloqué par une alarme", "Le poêle n'indique pas de code. Regarde celui affiché sur son panneau.",
        listOf(HOPPER, "Fermer la porte du poêle et le couvercle du réservoir.", BRAZIER, BRAZIER_SEAT), TECHNICIAN,
    )
    else -> AlarmHelp(
        code, "Alarme $code", "Ce code n'est pas décrit dans la notice du poêle.",
        listOf(COOL_DOWN, BRAZIER), TECHNICIAN,
    )
}

const val CLEAR_ALARM = "En dernier, sur le panneau du poêle, maintenir la touche 1 (marche/arrêt) quelques secondes. L'alarme disparaît si sa cause est réglée."
