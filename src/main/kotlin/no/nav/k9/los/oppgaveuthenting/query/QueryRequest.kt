package no.nav.k9.los.oppgaveuthenting.query

import no.nav.k9.los.oppgavedefinisjon.omraade.Områder
import no.nav.k9.los.oppgaveuthenting.query.dto.query.OppgaveQuery

data class QueryRequest(
    val tilgang: QueryTilgang,
    val område: Områder,
    val oppgaveQuery: OppgaveQuery,
    val fjernReserverte: Boolean = false,
    val avgrensning: Avgrensning? = null,
)

enum class QueryTilgang {
    KUN_KODE6,
    UTEN_KODE6,
    // For jobber som ikke kjøres på vegne av en saksbehandler.
    SYSTEM;

    companion object {
        fun forSaksbehandler(kode6: Boolean): QueryTilgang = if (kode6) KUN_KODE6 else UTEN_KODE6
    }
}

data class Avgrensning (
    val limit: Long = -1,
    val offset: Long = -1
) {
     companion object {
         fun maxAntall(antall: Long) : Avgrensning {
             return Avgrensning(
                 limit = antall
             )
         }

         fun paginert(sidestørrelse: Long, sidetall: Long) : Avgrensning {
             if (sidetall < 1) throw IllegalArgumentException("Paginering kriver sidetall 1 eller høyere!")
             return Avgrensning(
                 limit = sidestørrelse,
                 offset = (sidetall-1)*sidestørrelse
             )
         }
     }
}
