package fr.vincent.monpoele.core

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Une variable du poêle, telle que décrite par le serveur MCZ. */
@Serializable
data class Register(
    @SerialName("reg_key") val key: String,
    val offset: Int,
    val mask: Int = 0xFFFF,
    val formula: String = "#",
    @SerialName("formula_inverse") val inverse: String = "#",
    /** Valeur codée en décimal binaire : 0x23 signifie 23. */
    @SerialName("is_hex") val bcd: Boolean = false,
    @SerialName("set_min") val min: Double = 0.0,
    @SerialName("set_max") val max: Double = 0.0,
    @SerialName("enc_val") val labels: List<Label> = emptyList(),
    @SerialName("enable_val") val enabledWhen: List<Accepted> = emptyList(),
) {
    @Serializable
    data class Label(val value: Int, val lang: String, val description: String)

    @Serializable
    data class Accepted(val value: Int)

    fun decode(raw: Int): Double? {
        if (raw == READ_FAILED) return null
        val masked = raw and mask
        val number = if (bcd) masked.toString(16).toIntOrNull() ?: return null else masked
        return Formula.eval(formula, number.toDouble())
    }

    fun encode(value: Int): Int {
        val raw = Formula.eval(inverse, value.toDouble()).toInt()
        // Les limites des valeurs BCD (horloge) portent sur la valeur brute : 26 pour 2026.
        if ((if (bcd) raw else value).toDouble() !in min..max) throw StoveException("Valeur refusée par le poêle ($key = $value).")
        return if (bcd) raw.toString().toInt(16) else raw
    }

    companion object {
        /** Renvoyé par le module Wi-Fi quand une lecture a échoué. */
        const val READ_FAILED = 0x8000
    }
}

/** Calcule les formules de conversion du poêle : « #/2 », « int(#/4) +1 »... */
internal class Formula private constructor(private val text: String, private val value: Double) {
    private var i = 0

    private fun eat(token: String) = text.startsWith(token, i).also { if (it) i += token.length }

    private fun sum(): Double {
        var v = product()
        while (true) v = if (eat("+")) v + product() else if (eat("-")) v - product() else return v
    }

    private fun product(): Double {
        var v = factor()
        while (true) v = if (eat("*")) v * factor() else if (eat("/")) v / factor() else return v
    }

    private fun factor(): Double {
        if (eat("-")) return -factor()
        if (eat("#")) return value
        if (eat("int(")) return closed().toLong().toDouble()
        if (eat("(")) return closed()
        val start = i
        while (i < text.length && (text[i].isDigit() || text[i] == '.')) i++
        return text.substring(start, i).toDoubleOrNull() ?: unsupported()
    }

    private fun closed(): Double = sum().also { if (!eat(")")) unsupported() }

    private fun unsupported(): Nothing = throw StoveException("Formule du poêle non reconnue : $text")

    companion object {
        fun eval(formula: String, value: Double): Double {
            val f = Formula(formula.replace(" ", ""), value)
            return f.sum().also { if (f.i != f.text.length) f.unsupported() }
        }
    }
}
