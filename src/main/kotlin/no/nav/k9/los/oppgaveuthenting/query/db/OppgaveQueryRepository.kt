package no.nav.k9.los.oppgaveuthenting.query.db

import io.opentelemetry.instrumentation.annotations.WithSpan
import kotliquery.TransactionalSession
import kotliquery.queryOf
import kotliquery.sessionOf
import kotliquery.using
import no.nav.k9.los.domeneadaptere.eventtiloppgave.avp.kodeverk.AvpOppgavetypenavn
import no.nav.k9.los.domeneadaptere.eventtiloppgave.k9.kodeverk.K9Oppgavetypenavn
import no.nav.k9.los.domeneadaptere.eventtiloppgave.ung.kodeverk.UngOppgavetypenavn
import no.nav.k9.los.kodeverk.PersonBeskyttelseType
import no.nav.k9.los.oppgavedefinisjon.Oppgavestatus
import no.nav.k9.los.oppgavedefinisjon.feltdefinisjon.FeltdefinisjonRepository
import no.nav.k9.los.oppgavedefinisjon.feltdefinisjon.Kodeverkreferanse
import no.nav.k9.los.oppgavedefinisjon.feltdefinisjon.Synlighet
import no.nav.k9.los.oppgavedefinisjon.omraade.Områder
import no.nav.k9.los.oppgaveuthenting.query.QueryRequest
import no.nav.k9.los.oppgaveuthenting.query.QueryTilgang
import no.nav.k9.los.oppgaveuthenting.query.dto.felter.Oppgavefelt
import no.nav.k9.los.oppgaveuthenting.query.dto.felter.Verdiforklaring
import no.nav.k9.los.oppgaveuthenting.query.dto.resultat.OppgaveQueryRad
import no.nav.k9.los.oppgaveuthenting.query.mapping.OppgaveQueryToSqlMapper
import no.nav.k9.los.oppgaveuthenting.query.mapping.transientfeltutleder.GyldigeTransientFeltutleder
import org.slf4j.Logger
import org.slf4j.LoggerFactory
import org.slf4j.event.Level
import java.time.LocalDateTime
import javax.sql.DataSource

class OppgaveQueryRepository(
    val datasource: DataSource,
    val feltdefinisjonRepository: FeltdefinisjonRepository
) {
    private val log: Logger = LoggerFactory.getLogger("OppgaveQueryRepository")

    @WithSpan
    fun hentAlleFelter(område: Områder, queryTilgang: QueryTilgang, medKodeverk: Boolean = true): List<Oppgavefelt> {
        return using(sessionOf(datasource)) { session ->
            session.transaction { tx ->
                hentAlleFelterMedMer(
                    område,
                    queryTilgang,
                    medKodeverk = medKodeverk,
                    tx = tx
                ).map { it.oppgavefelt }
            }
        }
    }

    @WithSpan
    private fun hentAlleFelterMedMer(
        område: Områder,
        queryTilgang: QueryTilgang,
        medKodeverk: Boolean = true,
        tx: TransactionalSession
    ): List<OppgavefeltMedMer> {
        val felterFraDatabase = tx.run(
            queryOf(
                """
                    SELECT DISTINCT fo.ekstern_id as omrade,
                      fd.ekstern_id as kode,
                      fd.visningsnavn as visningsnavn,
                      fd.tolkes_som as tolkes_som,
                      fd.synlighet as synlighet,
                      fd.liste_type as liste_type,
                      fd.kodeverkreferanse as kodeverkreferanse,
                      fd.transient_feltutleder as transient_feltutleder
                    FROM Feltdefinisjon fd INNER JOIN Omrade fo ON (
                      fo.id = fd.omrade_id
                    )
                    WHERE fo.ekstern_id = :omrade_ekstern_id AND fd.synlighet != 'INTERNT'
                """.trimIndent(),
                mapOf("omrade_ekstern_id" to område.eksternId)
            ).map { row ->
                val kodeverk = if (medKodeverk) {
                    row.stringOrNull("kodeverkreferanse")?.let {
                        feltdefinisjonRepository.hentKodeverk(Kodeverkreferanse(it), tx)
                    }
                } else {
                    null
                }
                OppgavefeltMedMer(
                    Oppgavefelt(
                        område = Områder.fraEksternId(row.string("omrade")),
                        kode = row.string("kode"),
                        visningsnavn = row.string("visningsnavn"),
                        tolkes_som = row.string("tolkes_som"),
                        synlighet = Synlighet.valueOf(row.string("synlighet")),
                        listetype = row.boolean("liste_type"),
                        verdiforklaringerErUttømmende = kodeverk?.uttømmende ?: false,
                        verdiforklaringer = kodeverk?.let {
                            it.verdier.map { kodeverkverdi ->
                                Verdiforklaring(
                                    verdi = kodeverkverdi.verdi,
                                    visningsnavn = kodeverkverdi.visningsnavn,
                                    synlighet = kodeverkverdi.synlighet,
                                    gruppering = kodeverkverdi.gruppering,
                                    rekkefølge = kodeverkverdi.rekkefølge
                                )
                            }
                        } ?: emptyList()
                    ),
                    row.stringOrNull("transient_feltutleder")?.let { GyldigeTransientFeltutleder.hentFeltutleder(it) }
                )
            }.asList
        )

        val k9Oppgavetyper = K9Oppgavetypenavn.entries.map {
            Verdiforklaring(
                verdi = it.kode,
                visningsnavn = it.kode,
                synlighet = Synlighet.UNDER_STREKEN,
                gruppering = null
            )
        }
        val aktOppgavetyper = AvpOppgavetypenavn.entries.map {
            Verdiforklaring(
                verdi = it.kode,
                visningsnavn = it.navn,
                synlighet = Synlighet.OVER_STREKEN,
                gruppering = null
            )
        }
        val ungOppgavetyper = UngOppgavetypenavn.entries.map {
            Verdiforklaring(
                verdi = it.kode,
                visningsnavn = it.navn,
                synlighet = Synlighet.OVER_STREKEN,
                gruppering = null
            )
        }

        val personbeskyttelser = when (queryTilgang) {
            QueryTilgang.KUN_KODE6 -> listOf(PersonBeskyttelseType.KODE6)
            QueryTilgang.UTEN_KODE6 -> listOf(PersonBeskyttelseType.KODE7, PersonBeskyttelseType.EGEN_ANSATT)
            QueryTilgang.SYSTEM -> PersonBeskyttelseType.entries
        }

        val standardfelter = listOf(
            Oppgavefelt(
                null,
                "oppgavestatus",
                "Oppgavestatus",
                "String",
                synlighet = Synlighet.UNDER_STREKEN,
                verdiforklaringerErUttømmende = true,
                verdiforklaringer = Oppgavestatus.entries.map { oppgavestatus ->
                    Verdiforklaring(
                        verdi = oppgavestatus.kode,
                        visningsnavn = oppgavestatus.visningsnavn,
                        synlighet = Synlighet.OVER_STREKEN,
                        gruppering = null
                    )
                }
            ),
            Oppgavefelt(
                område = område,
                kode = "oppgavetype",
                visningsnavn = "Oppgavetype",
                tolkes_som = "String",
                synlighet = Synlighet.OVER_STREKEN,
                verdiforklaringer = when (område) {
                    Områder.K9 -> k9Oppgavetyper
                    Områder.AKTIVITETSPENGER -> aktOppgavetyper
                    Områder.UNGDOMSPROGRAMYTELSEN -> ungOppgavetyper
                }
            ),
            Oppgavefelt(
                område = null,
                kode = "oppgavetype",
                visningsnavn = "Oppgavetype",
                tolkes_som = "String",
                synlighet = Synlighet.SKJULT,
                verdiforklaringer = k9Oppgavetyper + aktOppgavetyper + ungOppgavetyper
            ),
            Oppgavefelt(
                område = null,
                "sistEndret",
                "Tidspunkt siste endring",
                "Timestamp",
                synlighet = Synlighet.UNDER_STREKEN,
                verdiforklaringer = listOf(),
            ),
            Oppgavefelt(
                område = null,
                kode = "personbeskyttelse",
                visningsnavn = "Personbeskyttelse",
                tolkes_som = "String",
                synlighet = Synlighet.OVER_STREKEN,
                verdiforklaringerErUttømmende = true,
                verdiforklaringer = personbeskyttelser.map {
                    Verdiforklaring(
                        verdi = it.kode,
                        visningsnavn = it.beskrivelse,
                        synlighet = Synlighet.OVER_STREKEN,
                        gruppering = null
                    )
                }
            ),
            Oppgavefelt(
                område = null,
                kode = "spørringstrategi",
                visningsnavn = "Spørringstrategi",
                tolkes_som = "String",
                synlighet = Synlighet.SKJULT,
                verdiforklaringerErUttømmende = true,
                verdiforklaringer = Spørringstrategi.entries.map {
                    Verdiforklaring(
                        it.name,
                        it.navn,
                        Synlighet.OVER_STREKEN,
                        null
                    )
                }
            ),
            Oppgavefelt(
                område = null,
                kode = "ferdigstiltDato",
                visningsnavn = "Ferdigstilt dato",
                tolkes_som = "Timestamp",
                synlighet = Synlighet.UNDER_STREKEN,
                verdiforklaringer = emptyList()
            ),
        ).map { OppgavefeltMedMer(it, null) }

        return (felterFraDatabase + standardfelter).sortedBy { it.oppgavefelt.visningsnavn }
    }

    @WithSpan
    fun query(
        request: QueryRequest,
        now: LocalDateTime
    ): List<OppgaveQueryRad> {
        return using(sessionOf(datasource)) {
            it.transaction { tx -> query(tx, request, now) }
        }
    }

    @WithSpan
    fun query(
        tx: TransactionalSession,
        request: QueryRequest,
        now: LocalDateTime
    ): List<OppgaveQueryRad> {
        val felter = hentAlleFelterMedMer(request.område, request.tilgang, medKodeverk = false, tx)
            .associateBy { felt -> OmrådeOgKode(felt.oppgavefelt.område, felt.oppgavefelt.kode) }

        val sqlBuilder = OppgaveQueryToSqlMapper.toSql(request, felter, now)
        loggSqlDebug(sqlBuilder)
        return tx.run(
            queryOf(sqlBuilder.getQuery(), sqlBuilder.getParams())
                .map(sqlBuilder::mapRowTilRad).asList
        )
    }

    private fun loggSqlDebug(oppgaveQuery: OppgaveQuerySqlBuilder) {
        log.atLevel(Level.DEBUG)
            .setMessage("Kjører følgende intrapolerte SQL: \n{}")
            .addArgument { oppgaveQuery.unsafeDebug() }
            .log()
    }
}
