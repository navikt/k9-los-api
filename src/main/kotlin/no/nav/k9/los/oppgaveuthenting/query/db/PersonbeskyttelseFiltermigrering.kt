package no.nav.k9.los.oppgaveuthenting.query.db

import kotliquery.TransactionalSession
import kotliquery.queryOf
import no.nav.k9.los.infrastruktur.db.TransactionalManager
import no.nav.k9.los.infrastruktur.utils.LosObjectMapper
import no.nav.k9.los.kodeverk.PersonBeskyttelseType
import no.nav.k9.los.oppgaveuthenting.query.dto.query.CombineOppgavefilter
import no.nav.k9.los.oppgaveuthenting.query.dto.query.FeltverdiOppgavefilter
import no.nav.k9.los.oppgaveuthenting.query.dto.query.OppgaveQuery
import no.nav.k9.los.oppgaveuthenting.query.dto.query.Oppgavefilter
import no.nav.k9.los.oppgaveuthenting.query.mapping.CombineOperator
import no.nav.k9.los.oppgaveuthenting.query.mapping.EksternFeltverdiOperator
import org.slf4j.LoggerFactory
import kotlin.time.measureTimedValue

internal class PersonbeskyttelseFiltermigrering(private val transactionalManager: TransactionalManager) {
    private val log = LoggerFactory.getLogger(javaClass)

    fun kjør() {
        val (antall, tidsbruk) = measureTimedValue {
            transactionalManager.transaction { tx ->
                migrer(tx, "oppgaveko_v3", "endret_tidspunkt", ":query") to
                    migrer(tx, "lagret_sok", "sist_endret", "cast(:query as jsonb)")
            }
        }
        log.info("Migrerte personbeskyttelsesfiltre: køer={}, lagredeSøk={}, tidsbruk={}", antall.first, antall.second, tidsbruk)
    }

    companion object {
        private fun migrer(tx: TransactionalSession, tabell: String, tidsstempel: String, queryVerdi: String): Int {
            val rader = tx.run(queryOf(
                """
            SELECT id, query FROM $tabell
            WHERE cast(query as text) LIKE '%KODE7_ELLER_EGEN_ANSATT%'
               OR cast(query as text) LIKE '%UGRADERT%'
               OR cast(query as text) LIKE '%UTEN_KODE6%'
            ORDER BY id FOR UPDATE
            """.trimIndent()
            ).map { it.long("id") to it.string("query") }.asList)

            val mapper = LosObjectMapper.instance
            return rader.count { (id, json) ->
                val gammel = mapper.readValue(json, OppgaveQuery::class.java)
                val ny = migrer(gammel)
                if (ny == gammel) return@count false

                check(tx.run(queryOf(
                    "UPDATE $tabell SET query = $queryVerdi, versjon = versjon + 1, $tidsstempel = localtimestamp WHERE id = :id",
                    mapOf("id" to id, "query" to mapper.writeValueAsString(ny)),
                ).asUpdate) == 1)
                true
            }
        }

        fun migrer(query: OppgaveQuery): OppgaveQuery = query.copy(filtere = query.filtere.mapNotNull(::migrer))

        private fun migrer(filter: Oppgavefilter): Oppgavefilter? = when (filter) {
            is CombineOppgavefilter -> migrerKombinasjon(filter)
            is FeltverdiOppgavefilter -> migrerFeltverdi(filter)
        }

        private fun migrerKombinasjon(filter: CombineOppgavefilter): Oppgavefilter? {
            val migrerteFiltere = filter.filtere.map(::migrer)
            if (filter.combineOperator == CombineOperator.OR && migrerteFiltere.any { it == null }) {
                return null
            }

            val resterendeFiltere = migrerteFiltere.filterNotNull()
            if (filter.combineOperator == CombineOperator.AND && resterendeFiltere.isEmpty()) {
                return null
            }
            return filter.copy(filtere = resterendeFiltere)
        }

        private fun migrerFeltverdi(filter: FeltverdiOppgavefilter): Oppgavefilter? {
            val kombinert = PersonBeskyttelseType.KODE7_ELLER_EGEN_ANSATT.kode
            val ugradert = PersonBeskyttelseType.UGRADERT.kode
            val utenKode6 = PersonBeskyttelseType.UTEN_KODE6.kode
            if (filter.område != null || filter.kode != "personbeskyttelse" ||
                filter.verdi.none { it == kombinert || it == ugradert || it == utenKode6 }
            ) {
                return filter
            }

            val negativ = when (filter.operator) {
                EksternFeltverdiOperator.EQUALS, EksternFeltverdiOperator.IN -> false
                EksternFeltverdiOperator.NOT_EQUALS, EksternFeltverdiOperator.NOT_IN -> true
                else -> error("Kan ikke migrere operator ${filter.operator} for personbeskyttelse")
            }
            if (!negativ && utenKode6 in filter.verdi) return null

            val andreVerdier = filter.verdi.filterNot { it == ugradert }.flatMap { verdi ->
                if (verdi == kombinert) listOf(
                    PersonBeskyttelseType.KODE7.kode,
                    PersonBeskyttelseType.EGEN_ANSATT.kode
                ) else listOf(verdi)
            }.distinct()
            val nyttFilter = filter.copy(
                operator = if (negativ) EksternFeltverdiOperator.NOT_IN else EksternFeltverdiOperator.IN,
                verdi = andreVerdier,
            )
            if (ugradert !in filter.verdi) return nyttFilter

            val ugradertFilter = FeltverdiOppgavefilter(
                område = null,
                kode = "personbeskyttelse",
                operator = EksternFeltverdiOperator.NOT_IN,
                verdi = listOf(
                    PersonBeskyttelseType.KODE7.kode,
                    PersonBeskyttelseType.EGEN_ANSATT.kode
                ),
            ).let {
                if (negativ) it.copy(operator = EksternFeltverdiOperator.IN) else it
            }
            if (andreVerdier.isEmpty()) return ugradertFilter

            return CombineOppgavefilter(
                combineOperator = if (negativ) CombineOperator.AND else CombineOperator.OR,
                filtere = listOf(nyttFilter, ugradertFilter),
            )
        }
    }
}
