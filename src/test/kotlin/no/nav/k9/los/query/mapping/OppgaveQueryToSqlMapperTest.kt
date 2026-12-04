package no.nav.k9.los.oppgaveuthenting.query.mapping

import assertk.assertThat
import assertk.assertions.contains
import assertk.assertions.containsOnly
import assertk.assertions.hasSize
import no.nav.k9.los.FeltType
import no.nav.k9.los.felter
import no.nav.k9.los.oppgavedefinisjon.Oppgavestatus
import no.nav.k9.los.oppgavedefinisjon.omraade.Områder
import no.nav.k9.los.oppgaveuthenting.query.QueryRequest
import no.nav.k9.los.oppgaveuthenting.query.QueryTilgang
import no.nav.k9.los.oppgaveuthenting.query.dto.query.CombineOppgavefilter
import no.nav.k9.los.oppgaveuthenting.query.dto.query.FeltverdiOppgavefilter
import no.nav.k9.los.oppgaveuthenting.query.dto.query.OppgaveQuery
import org.junit.jupiter.api.Test
import java.time.LocalDate
import java.time.LocalDateTime

class OppgaveQueryToSqlMapperTest {

    @Test
    fun `tilgangsvilkår og synlig personbeskyttelse bruker hver sin join`() {
        val filter = FeltverdiOppgavefilter(
            null, "personbeskyttelse", EksternFeltverdiOperator.NOT_IN, listOf("KODE7", "EGEN_ANSATT"),
        )
        val request = QueryRequest(QueryTilgang.UTEN_KODE6, Områder.K9, OppgaveQuery(listOf(filter)))
        val sql = OppgaveQueryToSqlMapper.toSql(request, felter, LocalDateTime.now()).getQuery()

        assertThat(Regex("JOIN oppgave_pep_cache").findAll(sql).toList()).hasSize(2)
        assertThat(sql).contains(
            "AND opc_tilgang.kode6 IS FALSE AND NOT (opc.kode7 IS TRUE OR opc.egen_ansatt IS TRUE)"
        )
    }

    @Test
    fun `finner riktige oppgavestatuser, for å utlede oppgave- og oppgavefeltverditabeller`() {
        val oppgaveQuery = OppgaveQuery(
            listOf(
                FeltverdiOppgavefilter(Områder.K9, "oppgavestatus", EksternFeltverdiOperator.EQUALS, listOf(Oppgavestatus.AAPEN.kode)),
                FeltverdiOppgavefilter(Områder.K9, "fagsystem", EksternFeltverdiOperator.NOT_EQUALS, listOf("Tullball")),
                CombineOppgavefilter(
                    CombineOperator.OR, listOf(
                        FeltverdiOppgavefilter(Områder.K9, "mottattDato", EksternFeltverdiOperator.LESS_THAN, listOf(LocalDate.of(2022, 1, 1))),
                        CombineOppgavefilter(
                            CombineOperator.AND, listOf(
                                FeltverdiOppgavefilter(
                                    Områder.K9,
                                    "oppgavestatus",
                                    EksternFeltverdiOperator.EQUALS,
                                    listOf(Oppgavestatus.LUKKET.kode)
                                ),
                            )
                        )
                    )
                )
            )
        )

        val oppgavestatuser = OppgaveQueryToSqlMapper.traverserFiltereOgFinnOppgavestatus(
            QueryRequest(QueryTilgang.SYSTEM, Områder.K9, oppgaveQuery),
        )

        assertThat(oppgavestatuser).containsOnly(Oppgavestatus.AAPEN, Oppgavestatus.LUKKET)
    }

    @Test
    fun `skal traversere hele treet med filtre og sette alle som betingelser, for ikke-lukkede oppgaver`() {
        val oppgaveQuery = OppgaveQuery(
            listOf(
                // 2 betingelser
                byggFilter(
                    FeltType.OPPGAVE_STATUS,
                    EksternFeltverdiOperator.IN,
                    Oppgavestatus.AAPEN.kode,
                    Oppgavestatus.VENTER.kode
                ),
                // 2 betingelser (starten og slutten på dagen) med feltkode og verdi
                byggFilter(FeltType.MOTTATT_DATO, EksternFeltverdiOperator.EQUALS, "2024-12-24"),
                // feltkode, 4 verdier
                byggFilter(FeltType.YTELSE_TYPE, EksternFeltverdiOperator.IN, "PSB", "OMP", "FOO", "BAR"),
            )
        )
        val sqlBuilder = OppgaveQueryToSqlMapper.toSql(
            QueryRequest(QueryTilgang.SYSTEM, Områder.K9, oppgaveQuery),
            felter,
            LocalDateTime.now()
        )

        assertThat(sqlBuilder.getQuery()).contains(sqlBuilder.getParams().keys)
        assertThat(sqlBuilder.getParams()).hasSize(12) // Antallet er spesifikt for partisjonerte tabeller
    }

    @Test
    fun `skal traversere hele treet med filtre og sette alle som betingelser, for partisjonert-tabell`() {
        val oppgaveQuery = OppgaveQuery(
            listOf(
                // 3 betingelser på status på oppgave_v3
                byggFilter(
                    FeltType.OPPGAVE_STATUS,
                    EksternFeltverdiOperator.IN,
                    Oppgavestatus.AAPEN.kode,
                    Oppgavestatus.VENTER.kode,
                    Oppgavestatus.LUKKET.kode,
                ),
                // 2 betingelser (starten og slutten på dagen) med feltkode og verdi
                byggFilter(FeltType.MOTTATT_DATO, EksternFeltverdiOperator.EQUALS, "2024-12-24"),
                // feltkode, 4 verdier
                byggFilter(FeltType.YTELSE_TYPE, EksternFeltverdiOperator.IN, "PSB", "OMP", "FOO", "BAR"),
            )
        )
        val sqlBuilder = OppgaveQueryToSqlMapper.toSql(
            QueryRequest(QueryTilgang.SYSTEM, Områder.K9, oppgaveQuery),
            felter,
            LocalDateTime.now()
        )

        assertThat(sqlBuilder.getQuery()).contains(sqlBuilder.getParams().keys)
        assertThat(sqlBuilder.getParams()).hasSize(13)
    }

    private fun byggFilter(
        feltType: FeltType,
        operator: EksternFeltverdiOperator,
        vararg verdier: String?
    ): FeltverdiOppgavefilter {
        return FeltverdiOppgavefilter(
            feltType.område,
            feltType.eksternId,
            operator,
            verdier.toList()
        )
    }
}
