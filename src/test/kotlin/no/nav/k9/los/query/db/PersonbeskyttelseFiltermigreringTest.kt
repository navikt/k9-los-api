package no.nav.k9.los.oppgaveuthenting.query.db

import kotliquery.queryOf
import no.nav.k9.los.AbstractPostgresTest
import no.nav.k9.los.infrastruktur.db.TransactionalManager
import no.nav.k9.los.infrastruktur.utils.LosObjectMapper
import no.nav.k9.los.kodeverk.PersonBeskyttelseType
import no.nav.k9.los.oppgaveuthenting.query.dto.query.CombineOppgavefilter
import no.nav.k9.los.oppgaveuthenting.query.dto.query.EnkelOrderFelt
import no.nav.k9.los.oppgaveuthenting.query.dto.query.FeltverdiOppgavefilter
import no.nav.k9.los.oppgaveuthenting.query.dto.query.OppgaveQuery
import no.nav.k9.los.oppgaveuthenting.query.mapping.CombineOperator
import no.nav.k9.los.oppgaveuthenting.query.mapping.EksternFeltverdiOperator.*
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class PersonbeskyttelseFiltermigreringTest : AbstractPostgresTest() {
    @Test
    fun `migrerer nøstede filtre og bevarer resten av spørringen`() {
        val ugradert = FeltverdiOppgavefilter(null, "personbeskyttelse", IN, listOf("UGRADERT"))
        val kombinert = FeltverdiOppgavefilter(null, "personbeskyttelse", EQUALS, listOf("KODE7_ELLER_EGEN_ANSATT"))
        val status = FeltverdiOppgavefilter(null, "oppgavestatus", IN, listOf("AAPEN"))
        val gammel = OppgaveQuery(
            filtere = listOf(CombineOppgavefilter(CombineOperator.OR, listOf(ugradert, kombinert)), status),
            order = listOf(EnkelOrderFelt(null, "sistEndret", false)),
        )
        val standard = FeltverdiOppgavefilter(null, "personbeskyttelse", NOT_IN, listOf("KODE7", "EGEN_ANSATT"))
        val forventet = gammel.copy(
            filtere = listOf(
                CombineOppgavefilter(CombineOperator.OR, listOf(standard, standard.copy(operator = IN))), status,
            )
        )

        val migrert = PersonbeskyttelseFiltermigrering.migrer(gammel)

        assertEquals(forventet, migrert)
        assertEquals(migrert, PersonbeskyttelseFiltermigrering.migrer(migrert))
        assertEquals(
            standard, FeltverdiOppgavefilter(
                område = null,
                kode = "personbeskyttelse",
                operator = NOT_IN,
                verdi = listOf(PersonBeskyttelseType.KODE7.kode, PersonBeskyttelseType.EGEN_ANSATT.kode),
            )
        )
    }

    @Test
    fun `fjerner positive UTEN_KODE6-filtre med korrekt nøsted semantikk`() {
        val utenKode6 = FeltverdiOppgavefilter(null, "personbeskyttelse", IN, listOf("UTEN_KODE6"))
        val utenKode6MedFlereVerdier =
            FeltverdiOppgavefilter(null, "personbeskyttelse", EQUALS, listOf("UTEN_KODE6", "KODE7"))
        val status = FeltverdiOppgavefilter(null, "oppgavestatus", IN, listOf("AAPEN"))
        val gammel = OppgaveQuery(
            listOf(
                utenKode6MedFlereVerdier,
                CombineOppgavefilter(CombineOperator.AND, listOf(utenKode6, status)),
                CombineOppgavefilter(CombineOperator.OR, listOf(status, utenKode6)),
            )
        )

        val migrert = PersonbeskyttelseFiltermigrering.migrer(gammel)

        assertEquals(
            OppgaveQuery(listOf(CombineOppgavefilter(CombineOperator.AND, listOf(status)))),
            migrert,
        )
        assertEquals(migrert, PersonbeskyttelseFiltermigrering.migrer(migrert))
    }

    @Test
    fun `beholder negative UTEN_KODE6-filtre`() {
        val negativt = FeltverdiOppgavefilter(null, "personbeskyttelse", NOT_IN, listOf("UTEN_KODE6"))

        assertEquals(
            OppgaveQuery(listOf(negativt)),
            PersonbeskyttelseFiltermigrering.migrer(OppgaveQuery(listOf(negativt))),
        )
    }

    @Test
    fun `migrerer negativt kombinasjonsvalg med flere verdier`() {
        val gammeltFilter =
            FeltverdiOppgavefilter(null, "personbeskyttelse", NOT_IN, listOf("KODE6", "KODE7_ELLER_EGEN_ANSATT"))
        val migrert = PersonbeskyttelseFiltermigrering.migrer(OppgaveQuery(listOf(gammeltFilter)))

        assertEquals(listOf(gammeltFilter.copy(verdi = listOf("KODE6", "KODE7", "EGEN_ANSATT"))), migrert.filtere)
    }

    @Test
    fun `gjentatt kjøring endrer ikke allerede migrerte køer og lagrede søk`() {
        val txManager = TransactionalManager(dataSource)
        val gammeltFilter = FeltverdiOppgavefilter(null, "personbeskyttelse", IN, listOf("UTEN_KODE6"))
        val gammelQuery = OppgaveQuery(listOf(gammeltFilter))
        val mapper = LosObjectMapper.instance
        val (køId, søkId) = txManager.transaction { tx ->
            val køId = tx.updateAndReturnGeneratedKey(queryOf(
                """
                INSERT INTO oppgaveko_v3(versjon, tittel, beskrivelse, query, fritt_valg_av_oppgave)
                VALUES (1, 'Standard', '', :query, false)
                """.trimIndent(),
                mapOf("query" to mapper.writeValueAsString(gammelQuery)),
            ))!!
            tx.run(queryOf(
                "insert into saksbehandler(epost, skjermet) values ('test@example.invalid', false)"
            ).asUpdate)
            val saksbehandlerId = tx.run(queryOf("select id from saksbehandler where epost = 'test@example.invalid'")
                .map { it.long("id") }.asSingle)!!
            tx.run(queryOf(
                """
                INSERT INTO saksbehandler_omrade(saksbehandler_id, omrade_id)
                SELECT :saksbehandlerId, id FROM omrade WHERE ekstern_id = 'K9'
                """.trimIndent(),
                mapOf("saksbehandlerId" to saksbehandlerId),
            ).asUpdate)
            val søkId = tx.updateAndReturnGeneratedKey(queryOf(
                """
                INSERT INTO lagret_sok(versjon, tittel, beskrivelse, sist_endret, query, laget_av)
                VALUES (1, 'Lagret søk', '', localtimestamp, cast(:query as jsonb), :saksbehandlerId)
                """.trimIndent(),
                mapOf("query" to mapper.writeValueAsString(gammelQuery), "saksbehandlerId" to saksbehandlerId),
            ))!!
            køId to søkId
        }
        val jobb = PersonbeskyttelseFiltermigrering(txManager)

        jobb.kjør()
        jobb.kjør()

        val forventet = OppgaveQuery(emptyList())
        txManager.transaction { tx ->
            listOf("oppgaveko_v3" to køId, "lagret_sok" to søkId).forEach { (tabell, id) ->
                val (versjon, query) = tx.run(queryOf("SELECT versjon, query FROM $tabell WHERE id = :id", mapOf("id" to id))
                    .map { it.long("versjon") to mapper.readValue(it.string("query"), OppgaveQuery::class.java) }.asSingle)!!
                assertEquals(2L, versjon)
                assertEquals(forventet, query)
            }
        }
    }
}
