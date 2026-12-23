package no.nav.k9.los.infrastruktur.abac.cache

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.Period

data class PepCacheLukkedeOppgaverBestilling(
    /** Maks antall oppgaver som forsøkes oppdatert. Ingen grense når null. */
    val maksAntall: Int? = null,
    /** Oppgaver som er oppdatert i PEP-cachen innenfor denne perioden hoppes over, f.eks. P1Y. Når null tas alle med som ikke er oppdatert etter bestillingen. */
    val minAlderSidenOppfrisking: Period? = null,
    val ferdigstiltFom: LocalDate? = null,
    val ferdigstiltTom: LocalDate? = null,
) {
    fun valider(): String? = when {
        maksAntall != null && maksAntall < 1 -> "maksAntall må være minst 1"
        minAlderSidenOppfrisking?.isNegative == true -> "minAlderSidenOppfrisking kan ikke være negativ"
        ferdigstiltFom != null && ferdigstiltTom != null && ferdigstiltFom > ferdigstiltTom ->
            "ferdigstiltFom kan ikke være etter ferdigstiltTom"
        else -> null
    }

    fun grense(nå: LocalDateTime): LocalDateTime = nå - (minAlderSidenOppfrisking ?: Period.ZERO)
}
