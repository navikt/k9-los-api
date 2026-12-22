package no.nav.k9.los.infrastruktur.abac.cache

import java.time.LocalDate
import java.time.Period

data class PepCacheLukkedeOppgaverBestilling(
    /** Maks antall oppgaver som forsøkes oppdatert, både lagrede og feilede. */
    val maksAntall: Int,
    /** Oppgaver som er oppdatert i PEP-cachen innenfor denne perioden hoppes over, f.eks. P1Y. */
    val minAlderSidenOppfrisking: Period,
    val ferdigstiltFom: LocalDate? = null,
    val ferdigstiltTom: LocalDate? = null,
) {
    fun valider(): String? = when {
        maksAntall < 1 -> "maksAntall må være minst 1"
        minAlderSidenOppfrisking.isNegative -> "minAlderSidenOppfrisking kan ikke være negativ"
        ferdigstiltFom != null && ferdigstiltTom != null && ferdigstiltFom > ferdigstiltTom ->
            "ferdigstiltFom kan ikke være etter ferdigstiltTom"
        else -> null
    }
}
