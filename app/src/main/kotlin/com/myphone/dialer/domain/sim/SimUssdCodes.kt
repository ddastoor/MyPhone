package com.myphone.dialer.domain.sim

import java.util.Locale

/** The SIM toolbox's three checks, each a USSD code the carrier answers on screen. */
enum class SimCheck(val label: String) {
    BALANCE("Balance & validity"),
    DATA("Data left"),
    OWN_NUMBER("My number"),
}

/**
 * Starting USSD codes per carrier. Carriers change these, so every code can be edited in the SIM
 * toolbox and the edit is kept per SIM. Unknown carriers start empty ("Set code").
 */
object SimUssdCodes {

    private val DEFAULTS: List<Pair<List<String>, Map<SimCheck, String>>> = listOf(
        listOf("jio") to mapOf(SimCheck.BALANCE to "*333#", SimCheck.DATA to "*333#", SimCheck.OWN_NUMBER to "*1#"),
        listOf("airtel") to mapOf(SimCheck.BALANCE to "*123#", SimCheck.DATA to "*121#", SimCheck.OWN_NUMBER to "*282#"),
        listOf("vi ", "vi india", "vodafone", "idea") to
            mapOf(SimCheck.BALANCE to "*199#", SimCheck.DATA to "*199#", SimCheck.OWN_NUMBER to "*199#"),
        listOf("bsnl", "cellone") to mapOf(SimCheck.BALANCE to "*123#", SimCheck.DATA to "*124#", SimCheck.OWN_NUMBER to "*888#"),
        listOf("mtnl") to mapOf(SimCheck.BALANCE to "*444#", SimCheck.DATA to "*444#", SimCheck.OWN_NUMBER to "*444#"),
    )

    fun defaultsFor(carrierName: String?): Map<SimCheck, String> {
        val name = " " + carrierName.orEmpty().lowercase(Locale.ROOT).trim() + " "
        return DEFAULTS.firstOrNull { (hints, _) -> hints.any { name.contains(if (it.endsWith(" ")) " $it" else it) } }
            ?.second
            .orEmpty()
    }

    /** A code the phone can send as USSD: *, #, digits only, starting with * or # and ending with #. */
    fun isValidCode(code: String): Boolean {
        val c = code.trim()
        return c.length in 3..40 && (c.startsWith("*") || c.startsWith("#")) && c.endsWith("#") &&
            c.all { it.isDigit() || it == '*' || it == '#' }
    }
}
