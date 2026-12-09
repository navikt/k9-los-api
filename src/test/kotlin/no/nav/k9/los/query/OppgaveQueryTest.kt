package no.nav.k9.los.oppgaveuthenting.query

import assertk.assertThat
import assertk.assertions.*
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.SerializationFeature
import com.fasterxml.jackson.module.kotlin.registerKotlinModule
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import no.nav.k9.los.infrastruktur.idtoken.IdTokenLocal
import no.nav.k9.los.infrastruktur.rest.CoroutineRequestContext
import no.nav.helse.dusseldorf.ktor.jackson.dusseldorfConfigured
import no.nav.k9.los.AbstractK9LosIntegrationTest
import no.nav.k9.los.FeltType
import no.nav.k9.los.OppgaveTestDataBuilder
import no.nav.k9.los.infrastruktur.abac.cache.PepCache
import no.nav.k9.los.infrastruktur.abac.cache.PepCacheRepository
import no.nav.k9.los.infrastruktur.abac.cache.TestRepository
import no.nav.k9.los.infrastruktur.db.TransactionalManager
import no.nav.k9.los.infrastruktur.utils.LosObjectMapper
import no.nav.k9.los.kodeverk.PersonBeskyttelseType
import no.nav.k9.los.oppgavedefinisjon.Oppgavestatus
import no.nav.k9.los.oppgavedefinisjon.omraade.Områder
import no.nav.k9.los.oppgaveuthenting.OppgaveRepository
import no.nav.k9.los.oppgaveuthenting.query.dto.query.*
import no.nav.k9.los.oppgaveuthenting.query.mapping.CombineOperator
import no.nav.k9.los.oppgaveuthenting.query.mapping.EksternFeltverdiOperator
import no.nav.k9.los.reservasjon.ReservasjonV3Tjeneste
import no.nav.k9.los.saksbehandleradmin.OpprettSaksbehandler
import no.nav.k9.los.saksbehandleradmin.TestSaksbehandlerRepository
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.koin.test.get
import org.slf4j.Logger
import org.slf4j.LoggerFactory
import java.io.StringWriter
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.*

class OppgaveQueryTest : AbstractK9LosIntegrationTest() {

    val logger: Logger = LoggerFactory.getLogger(OppgaveQueryTest::class.java)

    @Test
    fun `sjekker at oppgave-query kan kjøres mot database`() {
        OppgaveTestDataBuilder()
        val oppgaveQuery = OppgaveQuery(
            listOf(
                FeltverdiOppgavefilter(null, "oppgavestatus", EksternFeltverdiOperator.EQUALS, listOf(Oppgavestatus.AAPEN.kode)),
                FeltverdiOppgavefilter(null, "kildeområde", EksternFeltverdiOperator.EQUALS, listOf(Områder.K9)),
                FeltverdiOppgavefilter(null, "oppgavetype", EksternFeltverdiOperator.EQUALS, listOf("aksjonspunkt")),
                FeltverdiOppgavefilter(null, "oppgaveområde", EksternFeltverdiOperator.EQUALS, listOf("aksjonspunkt")),
                FeltverdiOppgavefilter(Områder.K9, "fagsystem", EksternFeltverdiOperator.NOT_EQUALS, listOf("Tullball")),
                CombineOppgavefilter(
                    CombineOperator.OR, listOf(
                        FeltverdiOppgavefilter(Områder.K9, "helautomatiskBehandlet", EksternFeltverdiOperator.NOT_EQUALS, listOf("false")),
                        FeltverdiOppgavefilter(Områder.K9, "mottattDato", EksternFeltverdiOperator.LESS_THAN, listOf(LocalDate.of(2022, 1, 1))),
                        CombineOppgavefilter(
                            CombineOperator.AND, listOf(
                                FeltverdiOppgavefilter(Områder.K9, "totrinnskontroll", EksternFeltverdiOperator.EQUALS, listOf("true")),
                            )
                        )
                    )
                )
            )
        )

        // Verifiserer at det ikke blir exceptions ved serialisering + deserialisering:
        val om = ObjectMapper().dusseldorfConfigured()
            .enable(SerializationFeature.INDENT_OUTPUT)
            .registerKotlinModule()
        val sw = StringWriter()
        om.writeValue(sw, oppgaveQuery)
        val json = sw.toString()
        om.readValue(json, OppgaveQuery::class.java)

        val result = get<OppgaveQueryService>().queryForOppgave(
            QueryRequest(
                QueryTilgang.SYSTEM,
                Områder.K9, oppgaveQuery
            )
        )
        assertThat(result).isEmpty()
    }

    @Test
    fun `sjekker at oppgave-query kan utvides ved flere verdier i filter`() {
        OppgaveTestDataBuilder()
            .medOppgaveFeltVerdi(FeltType.AKSJONSPUNKT, "5016")
            .lagOgLagre()

        val oppgaveQuery = OppgaveQuery(
            listOf(
                byggFilter(FeltType.AKSJONSPUNKT, EksternFeltverdiOperator.EQUALS, "5016")
            )
        )

        val result = get<OppgaveQueryService>().queryForOppgave(
            QueryRequest(
                QueryTilgang.SYSTEM,
                Områder.K9, oppgaveQuery
            )
        )
        assertThat(result).isNotEmpty()
    }

    @Test
    fun `sjekker at oppgave-query kan sammenligne timestamp`() {
        OppgaveTestDataBuilder()
            .medOppgaveFeltVerdi(FeltType.MOTTATT_DATO, "2023-05-15T00:00:00.000")
            .lagOgLagre()

        assertThat(
            get<OppgaveQueryService>().queryForOppgave(
                QueryRequest(
                    QueryTilgang.SYSTEM,
                    Områder.K9, OppgaveQuery(
                        listOf(
                            byggFilter(
                                FeltType.MOTTATT_DATO,
                                EksternFeltverdiOperator.GREATER_THAN,
                                "2023-05-14T00:00:00.000"
                            ),
                        )
                    )
                )
            )
        ).isNotEmpty()

        assertThat(
            get<OppgaveQueryService>().queryForOppgave(
                QueryRequest(
                    QueryTilgang.SYSTEM,
                    Områder.K9, OppgaveQuery(
                        listOf(
                            byggFilter(
                                FeltType.MOTTATT_DATO,
                                EksternFeltverdiOperator.LESS_THAN,
                                "2023-05-15T00:00:00.000"
                            ),
                        )
                    )
                )
            )
        ).isEmpty()

        assertThat(
            get<OppgaveQueryService>().queryForOppgave(
                QueryRequest(
                    QueryTilgang.SYSTEM,
                    Områder.K9, OppgaveQuery(
                        listOf(
                            byggFilter(
                                FeltType.MOTTATT_DATO,
                                EksternFeltverdiOperator.GREATER_THAN,
                                "2023-05-15T00:00:00.000"
                            ),
                        )
                    )
                )
            )
        ).isEmpty()

        assertThat(
            get<OppgaveQueryService>().queryForOppgave(
                QueryRequest(
                    QueryTilgang.SYSTEM,
                    Områder.K9, OppgaveQuery(
                        listOf(
                            byggFilter(
                                FeltType.MOTTATT_DATO,
                                EksternFeltverdiOperator.LESS_THAN,
                                "2023-05-16T00:00:00.000"
                            ),
                        )
                    )
                )
            )
        ).isNotEmpty()
    }

    @Test
    fun `sjekker at oppgave-query kan sjekke timestamp for likhet - urealistisk med timestamp`() {
        OppgaveTestDataBuilder()
            .medOppgaveFeltVerdi(FeltType.MOTTATT_DATO, "2023-05-15T00:00:00.000")
            .lagOgLagre()


        assertThat(
            get<OppgaveQueryService>().queryForOppgave(
                QueryRequest(
                    QueryTilgang.SYSTEM,
                    Områder.K9, OppgaveQuery(
                                listOf(
                                    byggFilter(
                                        FeltType.MOTTATT_DATO,
                                        EksternFeltverdiOperator.LESS_THAN_OR_EQUALS,
                                        "2023-05-15T00:00:00.000"
                                    ),
                                )
                            )
                )
            )
        ).isNotEmpty()

        assertThat(
            queryForOppgave(
                QueryRequest(
                    QueryTilgang.SYSTEM,
                    Områder.K9, OppgaveQuery(
           listOf(
               byggFilter(
                   FeltType.MOTTATT_DATO,
                   EksternFeltverdiOperator.EQUALS,
                   "2023-05-15T00:00:00.000"
               ),
           )
       )
                )
            )
        ).isNotEmpty()

        assertThat(
            queryForOppgave(
                QueryRequest(
                    QueryTilgang.SYSTEM,
                    Områder.K9, OppgaveQuery(
           listOf(
               byggFilter(
                   FeltType.MOTTATT_DATO,
                   EksternFeltverdiOperator.GREATER_THAN_OR_EQUALS,
                   "2023-05-15T00:00:00.000"
               ),
           )
       )
                )
            )
        ).isNotEmpty()
    }


    @Test
    fun `sjekker at oppgave-query med kun dato kan sjekkes mot timestamp`() {
        OppgaveTestDataBuilder()
            .medOppgaveFeltVerdi(FeltType.MOTTATT_DATO, "2023-05-15T00:00:00.000")
            .lagOgLagre()


        assertThat(
            queryForOppgave(
                QueryRequest(
                    QueryTilgang.SYSTEM,
                    Områder.K9, OppgaveQuery(
           listOf(
               byggFilter(
                   FeltType.MOTTATT_DATO,
                   EksternFeltverdiOperator.LESS_THAN_OR_EQUALS,
                   "2023-05-16"
               ),
           )
       )
                )
            )
        ).isNotEmpty()

        val request = QueryRequest(
            QueryTilgang.SYSTEM,
            Områder.K9, OppgaveQuery(
listOf(
byggFilter(FeltType.MOTTATT_DATO, EksternFeltverdiOperator.EQUALS, "2023-05-15"),
)
)
        )
        assertThat(
            queryForOppgave(
                request
            )
        ).isNotEmpty()

        assertThat(
            queryForOppgave(
                QueryRequest(
                    QueryTilgang.SYSTEM,
                    Områder.K9, OppgaveQuery(
           listOf(
               byggFilter(
                   FeltType.MOTTATT_DATO,
                   EksternFeltverdiOperator.GREATER_THAN_OR_EQUALS,
                   "2023-05-14"
               ),
           )
       )
                )
            )
        ).isNotEmpty()
    }

    @Test
    fun `sjekker at oppgave-query med boolean kan ha null`() {
        val behandlingUuid = UUID.randomUUID().toString()
        OppgaveTestDataBuilder()
            .medOppgaveFeltVerdi(FeltType.BEHANDLINGUUID, behandlingUuid)
            .lagOgLagre()   // avventerArbeidsgiver er null


        assertThat(
            queryForOppgave(
                QueryRequest(
                    QueryTilgang.SYSTEM,
                    Områder.K9, OppgaveQuery(
           listOf(
               byggFilter(FeltType.BEHANDLINGUUID, EksternFeltverdiOperator.EQUALS, behandlingUuid),
               byggFilter(FeltType.AVVENTER_ARBEIDSGIVER, EksternFeltverdiOperator.EQUALS, null),
           )
       )
                )
            )
        ).isNotEmpty()

        assertThat(
            queryForOppgave(
                QueryRequest(
                    QueryTilgang.SYSTEM,
                    Områder.K9, OppgaveQuery(
           listOf(
               byggFilter(FeltType.BEHANDLINGUUID, EksternFeltverdiOperator.EQUALS, behandlingUuid),
               byggFilter(FeltType.AVVENTER_ARBEIDSGIVER, EksternFeltverdiOperator.IN, null),
           )
       )
                )
            )
        ).isNotEmpty()

        assertThat(
            queryForOppgave(
                QueryRequest(
                    QueryTilgang.SYSTEM,
                    Områder.K9, OppgaveQuery(
           listOf(
               byggFilter(FeltType.BEHANDLINGUUID, EksternFeltverdiOperator.EQUALS, behandlingUuid),
               byggFilter(FeltType.AVVENTER_ARBEIDSGIVER, EksternFeltverdiOperator.IN, null, "true"),
           )
       )
                )
            )
        ).isNotEmpty()

        assertThat(
            queryForOppgave(
                QueryRequest(
                    QueryTilgang.SYSTEM,
                    Områder.K9, OppgaveQuery(
           listOf(
               byggFilter(FeltType.BEHANDLINGUUID, EksternFeltverdiOperator.EQUALS, behandlingUuid),
               byggFilter(FeltType.AVVENTER_ARBEIDSGIVER, EksternFeltverdiOperator.IN, "true"),
           )
       )
                )
            )
        ).isEmpty()

        assertThat(
            queryForOppgave(
                QueryRequest(
                    QueryTilgang.SYSTEM,
                    Områder.K9, OppgaveQuery(
           listOf(
               byggFilter(FeltType.BEHANDLINGUUID, EksternFeltverdiOperator.EQUALS, behandlingUuid),
               byggFilter(FeltType.AVVENTER_ARBEIDSGIVER, EksternFeltverdiOperator.EQUALS, "true"),
           )
       )
                )
            )
        ).isEmpty()

        assertThat(
            queryForOppgave(
                QueryRequest(
                    QueryTilgang.SYSTEM,
                    Områder.K9, OppgaveQuery(
           listOf(
               byggFilter(FeltType.BEHANDLINGUUID, EksternFeltverdiOperator.EQUALS, behandlingUuid),
               byggFilter(FeltType.AVVENTER_ARBEIDSGIVER, EksternFeltverdiOperator.EQUALS, "false"),
           )
       )
                )
            )
        ).isEmpty()
    }

    @Test
    fun `sjekker at oppgave-query med boolean med true`() {
        val behandlingUuid = UUID.randomUUID().toString()
        OppgaveTestDataBuilder()
            .medOppgaveFeltVerdi(FeltType.BEHANDLINGUUID, behandlingUuid)
            .medOppgaveFeltVerdi(FeltType.AVVENTER_ARBEIDSGIVER, "true")
            .lagOgLagre()


        assertThat(
            queryForOppgave(
                QueryRequest(
                    QueryTilgang.SYSTEM,
                    Områder.K9, OppgaveQuery(
           listOf(
               byggFilter(FeltType.BEHANDLINGUUID, EksternFeltverdiOperator.EQUALS, behandlingUuid),
               byggFilter(FeltType.AVVENTER_ARBEIDSGIVER, EksternFeltverdiOperator.EQUALS, null),
           )
       )
                )
            )
        ).isEmpty()

        assertThat(
            queryForOppgave(
                QueryRequest(
                    QueryTilgang.SYSTEM,
                    Områder.K9, OppgaveQuery(
           listOf(
               byggFilter(FeltType.BEHANDLINGUUID, EksternFeltverdiOperator.EQUALS, behandlingUuid),
               byggFilter(FeltType.AVVENTER_ARBEIDSGIVER, EksternFeltverdiOperator.IN, null),
           )
       )
                )
            )
        ).isEmpty()

        assertThat(
            queryForOppgave(
                QueryRequest(
                    QueryTilgang.SYSTEM,
                    Områder.K9, OppgaveQuery(
           listOf(
               byggFilter(FeltType.BEHANDLINGUUID, EksternFeltverdiOperator.EQUALS, behandlingUuid),
               byggFilter(FeltType.AVVENTER_ARBEIDSGIVER, EksternFeltverdiOperator.IN, null, "true"),
           )
       )
                )
            )
        ).isNotEmpty()

        assertThat(
            queryForOppgave(
                QueryRequest(
                    QueryTilgang.SYSTEM,
                    Områder.K9, OppgaveQuery(
           listOf(
               byggFilter(FeltType.BEHANDLINGUUID, EksternFeltverdiOperator.EQUALS, behandlingUuid),
               byggFilter(FeltType.AVVENTER_ARBEIDSGIVER, EksternFeltverdiOperator.EQUALS, "true"),
           )
       )
                )
            )
        ).isNotEmpty()

        assertThat(
            queryForOppgave(
                QueryRequest(
                    QueryTilgang.SYSTEM,
                    Områder.K9, OppgaveQuery(
           listOf(
               byggFilter(FeltType.BEHANDLINGUUID, EksternFeltverdiOperator.EQUALS, behandlingUuid),
               byggFilter(FeltType.AVVENTER_ARBEIDSGIVER, EksternFeltverdiOperator.IN, "true"),
           )
       )
                )
            )
        ).isNotEmpty()

        assertThat(
            queryForOppgave(
                QueryRequest(
                    QueryTilgang.SYSTEM,
                    Områder.K9, OppgaveQuery(
           listOf(
               byggFilter(FeltType.BEHANDLINGUUID, EksternFeltverdiOperator.EQUALS, behandlingUuid),
               byggFilter(FeltType.AVVENTER_ARBEIDSGIVER, EksternFeltverdiOperator.EQUALS, "false"),
           )
       )
                )
            )
        ).isEmpty()
    }

    @Test
    fun `sjekker at oppgave-query med flere datoer som ikke skal matche`() {
        val behandlingUuid = UUID.randomUUID().toString()
        OppgaveTestDataBuilder()
            .medOppgaveFeltVerdi(FeltType.BEHANDLINGUUID, behandlingUuid)
            .medOppgaveFeltVerdi(FeltType.MOTTATT_DATO, "2023-05-15T12:00:00.000")
            .lagOgLagre()


        assertThat(
            queryForOppgave(
                QueryRequest(
                    QueryTilgang.SYSTEM,
                    Områder.K9, OppgaveQuery(
           listOf(
               byggFilter(FeltType.BEHANDLINGUUID, EksternFeltverdiOperator.EQUALS, behandlingUuid),
               byggFilter(
                   FeltType.MOTTATT_DATO,
                   EksternFeltverdiOperator.NOT_EQUALS,
                   "2023-05-15"
               ),
           )
       )
                )
            )
        ).isEmpty()

        assertThat(
            queryForOppgave(
                QueryRequest(
                    QueryTilgang.SYSTEM,
                    Områder.K9, OppgaveQuery(
           listOf(
               byggFilter(FeltType.BEHANDLINGUUID, EksternFeltverdiOperator.EQUALS, behandlingUuid),
               byggFilter(
                   FeltType.MOTTATT_DATO,
                   EksternFeltverdiOperator.NOT_EQUALS,
                   "2023-05-15",
                   "2023-05-16"
               ),
           )
       )
                )
            )
        ).isEmpty()

        assertThat(
            queryForOppgave(
                QueryRequest(
                    QueryTilgang.SYSTEM,
                    Områder.K9, OppgaveQuery(
           listOf(
               byggFilter(FeltType.BEHANDLINGUUID, EksternFeltverdiOperator.EQUALS, behandlingUuid),
               byggFilter(
                   FeltType.MOTTATT_DATO,
                   EksternFeltverdiOperator.NOT_EQUALS,
                   "2023-05-14T00:00:00.000",
                   "2023-05-16T00:00:00.000"
               ),
           )
       )
                )
            )
        ).isNotEmpty()
    }

    @Test
    fun `Filtere uten feltverdier skal ha samme resultat som om filtret ikke er brukt`() {
        val behandlingUuid = UUID.randomUUID().toString()
        OppgaveTestDataBuilder()
            .medOppgaveFeltVerdi(FeltType.BEHANDLINGUUID, behandlingUuid)
            .lagOgLagre()


        assertThat(queryForOppgave(QueryRequest(QueryTilgang.SYSTEM, Områder.K9, OppgaveQuery(listOf())))).isNotEmpty()

        assertThat(
            queryForOppgave(
                QueryRequest(
                    QueryTilgang.SYSTEM,
                    Områder.K9, OppgaveQuery(
           listOf(
               byggFilter(FeltType.BEHANDLINGUUID, EksternFeltverdiOperator.IN),
           )
       )
                )
            )
        ).isNotEmpty()
    }

    @Test
    fun `sjekker at ekskluderer-verdi-query finner oppgaver som ikke har feltet`() {
        val testbuilder = OppgaveTestDataBuilder()
        testbuilder.medOppgaveFeltVerdi(FeltType.BEHANDLINGUUID, UUID.randomUUID().toString())
            //denne har IKKE fagsystem
            .lagOgLagre()

        val oppgaveQuery = OppgaveQuery(
            listOf(
                FeltverdiOppgavefilter(Områder.K9, "fagsystem", EksternFeltverdiOperator.NOT_EQUALS, listOf("K9PUNSJ"))
            )
        )

        val result = queryForOppgave(QueryRequest(QueryTilgang.SYSTEM, Områder.K9, oppgaveQuery))
        assertThat(result).hasSize(1)
    }

    @Test
    fun `sjekker at ekskluderer-verdi-query finner oppgaver som har feltet men annen verdi enn angitt`() {
        val testbuilder = OppgaveTestDataBuilder()
        testbuilder.medOppgaveFeltVerdi(FeltType.BEHANDLINGUUID, UUID.randomUUID().toString())
            .medOppgaveFeltVerdi(FeltType.FAGSYSTEM, "K9SAK")
            .lagOgLagre()

        val oppgaveQuery = OppgaveQuery(
            listOf(
                FeltverdiOppgavefilter(Områder.K9, "fagsystem", EksternFeltverdiOperator.NOT_EQUALS, listOf("K9PUNSJ"))
            )
        )

        val result = queryForOppgave(QueryRequest(QueryTilgang.SYSTEM, Områder.K9, oppgaveQuery))
        assertThat(result).hasSize(1)
    }

    @Test
    fun `sjekker at ekskluderer-verdi-query ikke finner oppgaver som har feltet med angitt verdi`() {
        val testbuilder = OppgaveTestDataBuilder()
        testbuilder.medOppgaveFeltVerdi(FeltType.BEHANDLINGUUID, UUID.randomUUID().toString())
            .medOppgaveFeltVerdi(FeltType.FAGSYSTEM, "K9PUNSJ")
            .lagOgLagre()

        val oppgaveQuery = OppgaveQuery(
            listOf(
                FeltverdiOppgavefilter(Områder.K9, "fagsystem", EksternFeltverdiOperator.NOT_EQUALS, listOf("K9PUNSJ"))
            )
        )

        val result = queryForOppgave(QueryRequest(QueryTilgang.SYSTEM, Områder.K9, oppgaveQuery))
        assertThat(result).isEmpty()
    }

    @Test
    fun `Systemspørring finner kode 6 uten personbeskyttelsesfilter`() {
        val eksternId = lagOppgaveMedPepCache(kode6 = true, kode7 = true, egenAnsatt = true)

        val query = OppgaveQuery(
            listOf(
                byggFilter(FeltType.BEHANDLINGUUID, EksternFeltverdiOperator.EQUALS, eksternId),
            )
        )

        assertThat(queryForOppgave(QueryRequest(QueryTilgang.SYSTEM, Områder.K9, query))).isNotEmpty()
    }

    @Test
    fun `Saksbehandlerspørring avgrenser kode 6 før telling og utelater oppgaver uten cache`() {
        val kode6 = lagOppgaveMedPepCache(kode6 = true)
        val kode6OgKode7 = lagOppgaveMedPepCache(kode6 = true, kode7 = true)
        val kode7 = lagOppgaveMedPepCache(kode7 = true)
        val egenAnsatt = lagOppgaveMedPepCache(egenAnsatt = true)
        val ordinær = lagOppgaveMedPepCache()
        val utenCache = lagOppgave()
        val oppgaver = byggFilter(
            FeltType.BEHANDLINGUUID, EksternFeltverdiOperator.IN, kode6, kode6OgKode7, kode7, egenAnsatt, ordinær, utenCache,
        )
        val utenKode7OgEgenAnsatt = byggFilter(
            FeltType.PERSONBESKYTTELSE, EksternFeltverdiOperator.NOT_IN,
            PersonBeskyttelseType.KODE7.kode, PersonBeskyttelseType.EGEN_ANSATT.kode,
        )
        val kunKode6 = byggFilter(
            FeltType.PERSONBESKYTTELSE, EksternFeltverdiOperator.EQUALS, PersonBeskyttelseType.KODE6.kode,
        )
        val queryService = get<OppgaveQueryService>()
        val skjermet = QueryRequest(QueryTilgang.KUN_KODE6, Områder.K9, OppgaveQuery(listOf(oppgaver)))
        val vanlig = skjermet.copy(tilgang = QueryTilgang.UTEN_KODE6)

        assertThat(queryService.queryForOppgave(skjermet).map { it.eksternId })
            .containsExactlyInAnyOrder(kode6, kode6OgKode7)
        assertThat(queryService.queryForOppgave(vanlig).map { it.eksternId })
            .containsExactlyInAnyOrder(kode7, egenAnsatt, ordinær)
        assertThat(queryService.queryForAntall(skjermet.copy(oppgaveQuery = OppgaveQuery(listOf(oppgaver, utenKode7OgEgenAnsatt)))))
            .isEqualTo(1L)
        assertThat(queryService.queryForAntall(vanlig.copy(oppgaveQuery = OppgaveQuery(listOf(oppgaver, utenKode7OgEgenAnsatt)))))
            .isEqualTo(1L)
        assertThat(queryService.queryForOppgave(vanlig.copy(oppgaveQuery = OppgaveQuery(listOf(oppgaver, kunKode6)))))
            .isEmpty()

        val eller = CombineOppgavefilter(CombineOperator.OR, listOf(kunKode6, utenKode7OgEgenAnsatt))
        assertThat(queryService.queryForOppgave(vanlig.copy(oppgaveQuery = OppgaveQuery(listOf(oppgaver, eller)))).map { it.eksternId })
            .containsExactly(ordinær)
    }

    @Test // Ikke tilgangskontroll, men kun ment for ytelsesoptimalisering
    fun `Resultat skal inneholde alle resultat uavhengig av forespurt sikkerhetsklassifisering hvis pepcache mangler`() {
        val eksternId = lagOppgave()

        val query = OppgaveQuery(
            listOf(
                byggFilter(FeltType.BEHANDLINGUUID, EksternFeltverdiOperator.EQUALS, eksternId),
                byggFilter(
                    FeltType.PERSONBESKYTTELSE,
                    EksternFeltverdiOperator.EQUALS,
                    PersonBeskyttelseType.KODE7_ELLER_EGEN_ANSATT.kode
                )
            )
        )

        assertThat(queryForOppgave(QueryRequest(QueryTilgang.SYSTEM, Områder.K9, query))).isNotEmpty()
    }

    @Test
    fun `Resultat skal kun inneholde ordinære oppgaver når filtre er satt`() {
        val eksternId = lagOppgaveMedPepCache()

        loggAlleOppgaverMedFelterOgCache()

        val query = OppgaveQuery(
            listOf(
                byggFilter(FeltType.BEHANDLINGUUID, EksternFeltverdiOperator.EQUALS, eksternId),
                byggFilter(
                    FeltType.PERSONBESKYTTELSE,
                    EksternFeltverdiOperator.EQUALS,
                    PersonBeskyttelseType.UGRADERT.kode
                )
            )
        )

        assertThat(queryForOppgave(QueryRequest(QueryTilgang.SYSTEM, Områder.K9, query))).isNotEmpty()
    }

    @Test
    fun `Resultat skal kun inneholde kode6-oppgaver når filtre er satt til kode6`() {
        val eksternId = lagOppgaveMedPepCache(kode6 = true)

        loggAlleOppgaverMedFelterOgCache()

        val query = OppgaveQuery(
            listOf(
                byggFilter(FeltType.BEHANDLINGUUID, EksternFeltverdiOperator.EQUALS, eksternId),
                byggFilter(
                    FeltType.PERSONBESKYTTELSE,
                    EksternFeltverdiOperator.EQUALS,
                    PersonBeskyttelseType.KODE6.kode
                )
            )
        )

        assertThat(queryForOppgave(QueryRequest(QueryTilgang.SYSTEM, Områder.K9, query))).isNotEmpty()
    }

    @Test
    fun `Ordinære oppgaver utelater kode 6, kode 7 og egen ansatt`() {
        val eksternId6 = lagOppgaveMedPepCache(kode6 = true)
        val eksternId7 = lagOppgaveMedPepCache(kode7 = true)
        val eksternIdEgenAnsatt = lagOppgaveMedPepCache(egenAnsatt = true)

        loggAlleOppgaverMedFelterOgCache()

        val query = OppgaveQuery(
            listOf(
                byggFilter(FeltType.BEHANDLINGUUID, EksternFeltverdiOperator.IN, eksternId6, eksternId7, eksternIdEgenAnsatt),
                byggFilter(
                    FeltType.PERSONBESKYTTELSE,
                    EksternFeltverdiOperator.EQUALS,
                    PersonBeskyttelseType.UGRADERT.kode
                )
            )
        )

        assertThat(queryForOppgave(QueryRequest(QueryTilgang.SYSTEM, Områder.K9, query))).isEmpty()
    }

    @Test
    fun `Kode 7 og egen ansatt kan filtreres hver for seg`() {
        val kode7 = lagOppgaveMedPepCache(kode7 = true)
        val egenAnsatt = lagOppgaveMedPepCache(egenAnsatt = true)
        val ordinær = lagOppgaveMedPepCache()
        val utenCache = lagOppgave()
        val filter = byggFilter(FeltType.BEHANDLINGUUID, EksternFeltverdiOperator.IN, kode7, egenAnsatt, ordinær, utenCache)

        fun treff(operator: EksternFeltverdiOperator, vararg beskyttelse: PersonBeskyttelseType): List<String> {
            val personbeskyttelse = byggFilter(FeltType.PERSONBESKYTTELSE, operator, *beskyttelse.map { it.kode }.toTypedArray())
            return queryForOppgave(QueryRequest(QueryTilgang.SYSTEM, Områder.K9, OppgaveQuery(listOf(filter, personbeskyttelse))))
                .map { it.eksternId }
        }

        assertThat(treff(EksternFeltverdiOperator.IN, PersonBeskyttelseType.KODE7)).containsExactly(kode7)
        assertThat(treff(EksternFeltverdiOperator.IN, PersonBeskyttelseType.EGEN_ANSATT)).containsExactly(egenAnsatt)
        assertThat(treff(EksternFeltverdiOperator.NOT_IN, PersonBeskyttelseType.KODE7, PersonBeskyttelseType.EGEN_ANSATT))
            .containsExactlyInAnyOrder(ordinær, utenCache)
    }

    @Test
    fun `Beslutter-kø skal inneholde oppgaver for k9sak-behandlinger med aksjonspunkt 5016`() {
        OppgaveTestDataBuilder()
            .medOppgaveFeltVerdi(FeltType.BEHANDLINGUUID, UUID.randomUUID().toString())
            .medOppgaveFeltVerdi(FeltType.LØSBART_AKSJONSPUNKT, "5016")
            .medOppgaveFeltVerdi(FeltType.LIGGER_HOS_BESLUTTER, true.toString())
            .lagOgLagre()

        val query = OppgaveQuery(
            listOf(
                byggFilter(FeltType.LIGGER_HOS_BESLUTTER, EksternFeltverdiOperator.EQUALS, "true"),
                byggFilter(
                    FeltType.PERSONBESKYTTELSE,
                    EksternFeltverdiOperator.EQUALS,
                    PersonBeskyttelseType.UGRADERT.kode
                )
            )
        )
        assertThat(queryForOppgave(QueryRequest(QueryTilgang.SYSTEM, Områder.K9, query))).hasSize(1)
    }

    @Test
    fun `Beslutter-kø skal inneholde oppgaver for k9klage-behandlinger med aksjonspunkt 5016`() {
        OppgaveTestDataBuilder(oppgaveTypeNavn = "k9klage")
            .medOppgaveFeltVerdi(FeltType.BEHANDLINGUUID, UUID.randomUUID().toString())
            .medOppgaveFeltVerdi(FeltType.LØSBART_AKSJONSPUNKT, "5016")
            .medOppgaveFeltVerdi(FeltType.LIGGER_HOS_BESLUTTER, true.toString())
            .lagOgLagre()

        val query = OppgaveQuery(
            listOf(
                byggFilter(FeltType.LIGGER_HOS_BESLUTTER, EksternFeltverdiOperator.EQUALS, "true"),
                byggFilter(
                    FeltType.PERSONBESKYTTELSE,
                    EksternFeltverdiOperator.EQUALS,
                    PersonBeskyttelseType.UGRADERT.kode
                )
            )
        )
        assertThat(queryForOppgave(QueryRequest(QueryTilgang.SYSTEM, Områder.K9, query))).hasSize(1)
    }

    @Test
    fun `Beslutter-kø for skal inneholde oppgaver for k9-tilbake-behandlinger med aksjonspunkt 5005`() {
        val eksternId = UUID.randomUUID().toString()
        OppgaveTestDataBuilder(oppgaveTypeNavn = "k9tilbake")
            .medOppgaveFeltVerdi(FeltType.BEHANDLINGUUID, eksternId)
            .medOppgaveFeltVerdi(FeltType.LØSBART_AKSJONSPUNKT, "5005")
            .medOppgaveFeltVerdi(FeltType.LIGGER_HOS_BESLUTTER, true.toString())
            .lagOgLagre()

        val query = OppgaveQuery(
            listOf(
                byggFilter(FeltType.LIGGER_HOS_BESLUTTER, EksternFeltverdiOperator.EQUALS, "true"),
                byggFilter(
                    FeltType.PERSONBESKYTTELSE,
                    EksternFeltverdiOperator.EQUALS,
                    PersonBeskyttelseType.UGRADERT.kode
                )
            )
        )
        assertThat(queryForOppgave(QueryRequest(QueryTilgang.SYSTEM, Områder.K9, query))).hasSize(1)
    }

    @Test
    fun `queryRequest som vil fjerne reserverte oppgaver skal kun få ureserverte`() = runTest {
        val testSaksbehandlerRepository = get<TestSaksbehandlerRepository>()

        val saksbehandler = run {
            val ident = "test"
            testSaksbehandlerRepository.opprettSaksbehandler(
                OpprettSaksbehandler(
                    områder = listOf(Områder.K9),
                    navident = ident,
                    navn = ident,
                    epost = ident + "@nav.no",
                    enhet = "1234",
                )
            )
            testSaksbehandlerRepository.hentAlleSaksbehandlere()
        }.get(0)

        val builder = OppgaveTestDataBuilder()
        builder.lagOgLagre(Oppgavestatus.AAPEN)
        builder.lagre(builder.lag(reservasjonsnøkkel = "test"))

        val reservasjonstjeneste = get<ReservasjonV3Tjeneste>()
        withContext(CoroutineRequestContext(IdTokenLocal(), Områder.K9)) {
            reservasjonstjeneste.taReservasjon(
                Områder.K9,
                "test",
                saksbehandler.id,
                saksbehandler.id,
                "test",
                LocalDateTime.now(),
                LocalDateTime.now().plusDays(2)
            )
        }

        val query = OppgaveQuery(
            listOf(
                byggFilter(
                    FeltType.OPPGAVE_STATUS,
                    EksternFeltverdiOperator.IN,
                    Oppgavestatus.AAPEN.kode
                )
            )
        )

        val queryService = get<OppgaveQueryService>()

        assertThat(queryService.queryForAntall(QueryRequest(QueryTilgang.SYSTEM, Områder.K9, query, fjernReserverte = true))).isEqualTo(1)

        assertThat(queryService.queryForAntall(QueryRequest(QueryTilgang.SYSTEM, Områder.K9, query, fjernReserverte = false))).isEqualTo(2)
    }

    @Test
    fun `queryRequest limit og paginering`() {
        val builder = OppgaveTestDataBuilder()
        val oppgave1 = builder.lagOgLagre(Oppgavestatus.AAPEN)
        val oppgave2 = builder.lagOgLagre(Oppgavestatus.AAPEN)

        val query = OppgaveQuery(
            filtere = listOf(
                byggFilter(
                    FeltType.OPPGAVE_STATUS,
                    EksternFeltverdiOperator.IN,
                    Oppgavestatus.AAPEN.kode
                )
            ),
            order = listOf(
                EnkelOrderFelt(område = Områder.K9, kode = FeltType.MOTTATT_DATO.eksternId, økende = true)
            )
        )

        val queryService = get<OppgaveQueryService>()

        assertThat(queryService.queryForAntall(QueryRequest(QueryTilgang.SYSTEM, Områder.K9, query))).isEqualTo(2)

        assertThat(
            queryService.queryForOppgave(
                QueryRequest(QueryTilgang.SYSTEM, Områder.K9, query,
                    avgrensning = Avgrensning.maxAntall(1)
                )
            ).size
        ).isEqualTo(1)

        assertThat(queryService.queryForAntall(QueryRequest(QueryTilgang.SYSTEM, Områder.K9,query))).isEqualTo(2)

        val søk1 = queryService.queryForOppgaveEksternId(QueryRequest(QueryTilgang.SYSTEM, Områder.K9, query, avgrensning = Avgrensning.paginert(1, 1)))
        val søk2 = queryService.queryForOppgaveEksternId(QueryRequest(QueryTilgang.SYSTEM, Områder.K9, query, avgrensning = Avgrensning.paginert(1, 2)))

        assertThat(søk1.size).isEqualTo(1)
        assertThat(søk2.size).isEqualTo(1)

        assertThat(søk1.get(0)).isNotEqualTo(søk2.get(0))
        assertThat(søk1.get(0).eksternId).isIn(oppgave1.eksternId, oppgave2.eksternId)
        assertThat(søk2.get(0).eksternId).isIn(oppgave1.eksternId, oppgave2.eksternId)
    }

    @Test
    fun `kan finne lukkede oppgaver, fra partisjonert tabell`() {
        OppgaveTestDataBuilder()
            .lagOgLagre()

        OppgaveTestDataBuilder()
            .lagOgLagre(Oppgavestatus.LUKKET)

        val oppgaveQuery = OppgaveQuery(
            listOf(
                byggFilter(FeltType.OPPGAVE_STATUS, EksternFeltverdiOperator.IN, Oppgavestatus.LUKKET.kode),
            )
        )

        assertThat(queryForOppgave(QueryRequest(QueryTilgang.SYSTEM, Områder.K9, oppgaveQuery)).size).isEqualTo(1)
    }

    @Test
    fun `oppgavequery med filter på oppgavestatus skal håndtere alle statuser`() {
        OppgaveTestDataBuilder()
            .lagOgLagre()

        OppgaveTestDataBuilder()
            .lagOgLagre(Oppgavestatus.LUKKET)


        val oppgaveQuery = OppgaveQuery(
            listOf(
                byggFilter(FeltType.OPPGAVE_STATUS, EksternFeltverdiOperator.IN, Oppgavestatus.AAPEN.kode),
            )
        )

        assertThat(queryForOppgave(QueryRequest(QueryTilgang.SYSTEM, Områder.K9, oppgaveQuery)).size).isEqualTo(1)

        val oppgaveQuery2 = OppgaveQuery(
            listOf(
                byggFilter(FeltType.OPPGAVE_STATUS, EksternFeltverdiOperator.IN, Oppgavestatus.VENTER.kode),
            )
        )

        assertThat(queryForOppgave(QueryRequest(QueryTilgang.SYSTEM, Områder.K9, oppgaveQuery2)).size).isEqualTo(0)

        val oppgaveQuery4 = OppgaveQuery(
            listOf(
            )
        )

        assertThat(queryForOppgave(QueryRequest(QueryTilgang.SYSTEM, Områder.K9, oppgaveQuery4)).size).isEqualTo(2)

        val oppgaveQuery5 = OppgaveQuery(
            listOf(
                byggFilter(
                    FeltType.OPPGAVE_STATUS,
                    EksternFeltverdiOperator.IN,
                    Oppgavestatus.LUKKET.kode,
                    Oppgavestatus.AAPEN.kode
                ),
            )
        )

        assertThat(queryForOppgave(QueryRequest(QueryTilgang.SYSTEM, Områder.K9, oppgaveQuery5)).size).isEqualTo(2)
    }

    @Test
    fun `Resultat skal ikke inneholde kode7 eller ordinære oppgaver når filtre er satt til kode6 oppgaver`() {
        val eksternId7 = lagOppgaveMedPepCache(kode7 = true)
        val eksternIdOrdinær = lagOppgaveMedPepCache()

        loggAlleOppgaverMedFelterOgCache()

        val query = OppgaveQuery(
            listOf(
                byggFilter(FeltType.BEHANDLINGUUID, EksternFeltverdiOperator.EQUALS, eksternId7, eksternIdOrdinær),
                byggFilter(
                    FeltType.PERSONBESKYTTELSE,
                    EksternFeltverdiOperator.EQUALS,
                    PersonBeskyttelseType.KODE6.kode
                )
            )
        )

        assertThat(queryForOppgave(QueryRequest(QueryTilgang.SYSTEM, Områder.K9, query))).isEmpty()
    }

    @Test
    fun `sjekk at ferdigstiltDato kan brukes som felt`() {
        val oppgaveTestDataBuilder = OppgaveTestDataBuilder()

        // lager to oppgaver, en ferdigstilt i dag og en ferdigstilt 1. januar 2025
        oppgaveTestDataBuilder
            .lagOgLagre(
                status = Oppgavestatus.LUKKET,
            )
        val oppgaveLukketFørsteJanuar = oppgaveTestDataBuilder
            .lagOgLagre(
                status = Oppgavestatus.LUKKET,
                endretTidspunkt = LocalDateTime.of(2025, 1, 1, 0, 0, 0)
            )

        val resultat = get<OppgaveQueryService>().queryForOppgaveEksternId(
            QueryRequest(
                QueryTilgang.SYSTEM,
                Områder.K9, OppgaveQuery(
   filtere = listOf(
       byggFilter(FeltType.FERDIGSTILT_DATO, EksternFeltverdiOperator.EQUALS, "2025-01-01"),
       byggFilter(FeltType.OPPGAVE_STATUS, EksternFeltverdiOperator.EQUALS, "LUKKET"),
   ),
   select = listOf(),
)
            )
        )
        assertThat(resultat.map { it.eksternId }).containsOnly(oppgaveLukketFørsteJanuar.eksternId)
    }

    @Test
    fun `sjekk at ferdigstiltDato returneres som select-felt i uttrekk`() {
        val oppgaveTestDataBuilder = OppgaveTestDataBuilder()

        oppgaveTestDataBuilder.lagOgLagre(
            status = Oppgavestatus.LUKKET,
            endretTidspunkt = LocalDateTime.of(2025, 3, 15, 0, 0, 0)
        )

        val resultat = executeQuery(
            QueryRequest(
                QueryTilgang.SYSTEM,
                Områder.K9, OppgaveQuery(
   filtere = listOf(
       byggFilter(FeltType.OPPGAVE_STATUS, EksternFeltverdiOperator.EQUALS, "LUKKET"),
   ),
   select = listOf(
       EnkelSelectFelt(område = null, kode = "ferdigstiltDato"),
   ),
)
            )
        )

        val ferdigstiltVerdi = resultat.first().feltverdier.first { it.kode == "ferdigstiltDato" }.verdi
        assertThat(ferdigstiltVerdi).isNotNull()
        assertThat(ferdigstiltVerdi).isEqualTo("2025-03-15")
    }


    @Test
    fun `queryForGruppering grupperer oppgaver på angitt felt`() {
        val builder = OppgaveTestDataBuilder()
        builder.medOppgaveFeltVerdi(FeltType.BEHANDLING_TYPE, "BT-002").lagOgLagre()
        builder.medOppgaveFeltVerdi(FeltType.BEHANDLING_TYPE, "BT-002").lagOgLagre()
        builder.medOppgaveFeltVerdi(FeltType.BEHANDLING_TYPE, "BT-004").lagOgLagre()

        val query = OppgaveQuery(
            filtere = listOf(
                byggFilter(FeltType.OPPGAVE_STATUS, EksternFeltverdiOperator.IN, Oppgavestatus.AAPEN.kode)
            ),
            select = listOf(
                EnkelSelectFelt(Områder.K9, "behandlingTypekode"),
                AggregertSelectFelt(Aggregeringsfunksjon.ANTALL),
            ),
        )

        val queryService = get<OppgaveQueryService>()
        val resultat = queryService.query(QueryRequest(QueryTilgang.SYSTEM, Områder.K9, query))

        val grupper = resultat
        assertThat(grupper).hasSize(2)
        val bt002 = grupper.first { it.feltverdier.first().verdi == "BT-002" }
        val bt004 = grupper.first { it.feltverdier.first().verdi == "BT-004" }
        assertThat(bt002.aggregeringer.first { it.type == Aggregeringsfunksjon.ANTALL }.verdi).isEqualTo(2L)
        assertThat(bt004.aggregeringer.first { it.type == Aggregeringsfunksjon.ANTALL }.verdi).isEqualTo(1L)
    }

    @Test
    fun `queryForGruppering på felt uten område`() {
        val builder = OppgaveTestDataBuilder()
        builder.lagOgLagre(Oppgavestatus.AAPEN)
        builder.lagOgLagre(Oppgavestatus.AAPEN)
        builder.lagOgLagre(Oppgavestatus.VENTER)

        val query = OppgaveQuery(
            filtere = listOf(
                byggFilter(FeltType.OPPGAVE_STATUS, EksternFeltverdiOperator.IN, Oppgavestatus.AAPEN.kode, Oppgavestatus.VENTER.kode)
            ),
            select = listOf(
                EnkelSelectFelt(null, "oppgavestatus"),
                AggregertSelectFelt(Aggregeringsfunksjon.ANTALL),
            ),
        )

        val queryService = get<OppgaveQueryService>()
        val resultat = queryService.query(QueryRequest(QueryTilgang.SYSTEM, Områder.K9, query))

        val grupper = resultat
        assertThat(grupper).hasSize(2)
        val aapen = grupper.first { it.feltverdier.first().verdi == Oppgavestatus.AAPEN.kode }
        val venter = grupper.first { it.feltverdier.first().verdi == Oppgavestatus.VENTER.kode }
        assertThat(aapen.aggregeringer.first { it.type == Aggregeringsfunksjon.ANTALL }.verdi).isEqualTo(2L)
        assertThat(venter.aggregeringer.first { it.type == Aggregeringsfunksjon.ANTALL }.verdi).isEqualTo(1L)
    }

    @Test
    fun `queryForAntall ignorerer select og order fra gruppert query`() {
        val builder = OppgaveTestDataBuilder()
        builder.medOppgaveFeltVerdi(FeltType.BEHANDLING_TYPE, "BT-002").lagOgLagre()
        builder.medOppgaveFeltVerdi(FeltType.BEHANDLING_TYPE, "BT-002").lagOgLagre()
        builder.medOppgaveFeltVerdi(FeltType.BEHANDLING_TYPE, "BT-004").lagOgLagre()

        val query = OppgaveQuery(
            filtere = listOf(
                byggFilter(FeltType.OPPGAVE_STATUS, EksternFeltverdiOperator.IN, Oppgavestatus.AAPEN.kode)
            ),
            select = listOf(
                EnkelSelectFelt(Områder.K9, "behandlingTypekode"),
                AggregertSelectFelt(Aggregeringsfunksjon.ANTALL),
            ),
            order = listOf(
                EnkelOrderFelt(Områder.K9, "behandlingTypekode", true),
            ),
        )

        val queryService = get<OppgaveQueryService>()
        assertThat(queryService.queryForAntall(QueryRequest(QueryTilgang.SYSTEM, Områder.K9, query))).isEqualTo(3L)
    }

    @Test
    fun `queryForGruppering respekterer order på grupperingsfelt`() {
        val builder = OppgaveTestDataBuilder()
        builder.medOppgaveFeltVerdi(FeltType.BEHANDLING_TYPE, "BT-004").lagOgLagre()
        builder.medOppgaveFeltVerdi(FeltType.BEHANDLING_TYPE, "BT-002").lagOgLagre()
        builder.medOppgaveFeltVerdi(FeltType.BEHANDLING_TYPE, "BT-002").lagOgLagre()

        val query = OppgaveQuery(
            filtere = listOf(
                byggFilter(FeltType.OPPGAVE_STATUS, EksternFeltverdiOperator.IN, Oppgavestatus.AAPEN.kode)
            ),
            select = listOf(
                EnkelSelectFelt(Områder.K9, "behandlingTypekode"),
                AggregertSelectFelt(Aggregeringsfunksjon.ANTALL),
            ),
            order = listOf(
                EnkelOrderFelt(Områder.K9, "behandlingTypekode", true),
            ),
        )

        val queryService = get<OppgaveQueryService>()
        val resultat = queryService.query(QueryRequest(QueryTilgang.SYSTEM, Områder.K9, query))

        val grupper = resultat
        assertThat(grupper.map { it.feltverdier.first().verdi }).containsExactly("BT-002", "BT-004")
    }

    @Test
    fun `queryForGruppering respekterer order på aggregert ANTALL fallende`() {
        val builder = OppgaveTestDataBuilder()
        builder.medOppgaveFeltVerdi(FeltType.BEHANDLING_TYPE, "BT-001").lagOgLagre()
        builder.medOppgaveFeltVerdi(FeltType.BEHANDLING_TYPE, "BT-001").lagOgLagre()
        builder.medOppgaveFeltVerdi(FeltType.BEHANDLING_TYPE, "BT-001").lagOgLagre()
        builder.medOppgaveFeltVerdi(FeltType.BEHANDLING_TYPE, "BT-002").lagOgLagre()
        builder.medOppgaveFeltVerdi(FeltType.BEHANDLING_TYPE, "BT-002").lagOgLagre()
        builder.medOppgaveFeltVerdi(FeltType.BEHANDLING_TYPE, "BT-003").lagOgLagre()

        val query = OppgaveQuery(
            filtere = listOf(
                byggFilter(FeltType.OPPGAVE_STATUS, EksternFeltverdiOperator.IN, Oppgavestatus.AAPEN.kode)
            ),
            select = listOf(
                EnkelSelectFelt(Områder.K9, "behandlingTypekode"),
                AggregertSelectFelt(Aggregeringsfunksjon.ANTALL),
            ),
            order = listOf(
                AggregertOrderFelt(Aggregeringsfunksjon.ANTALL, økende = false),
            ),
        )

        val resultat = get<OppgaveQueryService>().query(QueryRequest(QueryTilgang.SYSTEM, Områder.K9, query))

        val grupper = resultat
        assertThat(grupper.map { it.feltverdier.first().verdi }).containsExactly("BT-001", "BT-002", "BT-003")
        assertThat(grupper.map { it.aggregeringer.first { agg -> agg.type == Aggregeringsfunksjon.ANTALL }.verdi }).containsExactly(3L, 2L, 1L)
    }

    @Test
    fun `queryForGruppering med mixed order gir deterministisk resultat`() {
        val builder = OppgaveTestDataBuilder()
        builder.medOppgaveFeltVerdi(FeltType.BEHANDLING_TYPE, "BT-003").lagOgLagre()
        builder.medOppgaveFeltVerdi(FeltType.BEHANDLING_TYPE, "BT-003").lagOgLagre()
        builder.medOppgaveFeltVerdi(FeltType.BEHANDLING_TYPE, "BT-001").lagOgLagre()
        builder.medOppgaveFeltVerdi(FeltType.BEHANDLING_TYPE, "BT-001").lagOgLagre()
        builder.medOppgaveFeltVerdi(FeltType.BEHANDLING_TYPE, "BT-002").lagOgLagre()

        val query = OppgaveQuery(
            filtere = listOf(
                byggFilter(FeltType.OPPGAVE_STATUS, EksternFeltverdiOperator.IN, Oppgavestatus.AAPEN.kode)
            ),
            select = listOf(
                EnkelSelectFelt(Områder.K9, "behandlingTypekode"),
                AggregertSelectFelt(Aggregeringsfunksjon.ANTALL),
            ),
            order = listOf(
                AggregertOrderFelt(Aggregeringsfunksjon.ANTALL, økende = false),
                EnkelOrderFelt(Områder.K9, "behandlingTypekode", true),
            ),
        )

        val resultat = get<OppgaveQueryService>().query(QueryRequest(QueryTilgang.SYSTEM, Områder.K9, query))

        val grupper = resultat
        assertThat(grupper.map { it.feltverdier.first().verdi }).containsExactly("BT-001", "BT-003", "BT-002")
    }

    @Test
    fun `queryForGruppering avviser aggregert order som ikke finnes i select`() {
        OppgaveTestDataBuilder()
            .medOppgaveFeltVerdi(FeltType.BEHANDLING_TYPE, "BT-001")
            .lagOgLagre()

        val query = OppgaveQuery(
            filtere = listOf(
                byggFilter(FeltType.OPPGAVE_STATUS, EksternFeltverdiOperator.IN, Oppgavestatus.AAPEN.kode)
            ),
            select = listOf(
                EnkelSelectFelt(Områder.K9, "behandlingTypekode"),
                AggregertSelectFelt(Aggregeringsfunksjon.ANTALL),
            ),
            order = listOf(
                AggregertOrderFelt(
                    funksjon = Aggregeringsfunksjon.SUM,
                    område = Områder.K9,
                    kode = FeltType.FEILUTBETALT_BELØP.eksternId,
                    økende = false
                )
            )
        )

        val exception = assertThrows<IllegalArgumentException> {
            get<OppgaveQueryService>().query(QueryRequest(QueryTilgang.SYSTEM, Områder.K9, query))
        }
        assertThat(exception.message).isNotNull().contains("Fant ingen aggregert felt for sortering")
    }

    @Test
    fun `queryForGruppering avviser tvetydig aggregert order`() {
        OppgaveTestDataBuilder()
            .medOppgaveFeltVerdi(FeltType.BEHANDLING_TYPE, "BT-001")
            .lagOgLagre()

        val query = OppgaveQuery(
            filtere = listOf(
                byggFilter(FeltType.OPPGAVE_STATUS, EksternFeltverdiOperator.IN, Oppgavestatus.AAPEN.kode)
            ),
            select = listOf(
                EnkelSelectFelt(Områder.K9, "behandlingTypekode"),
                AggregertSelectFelt(Aggregeringsfunksjon.ANTALL),
                AggregertSelectFelt(Aggregeringsfunksjon.ANTALL),
            ),
            order = listOf(
                AggregertOrderFelt(Aggregeringsfunksjon.ANTALL, økende = false),
            ),
        )

        val exception = assertThrows<IllegalArgumentException> {
            get<OppgaveQueryService>().query(QueryRequest(QueryTilgang.SYSTEM, Områder.K9, query))
        }
        assertThat(exception.message).isNotNull().contains("Aggregert sortering er tvetydig")
    }

    @Test
    fun `queryForGruppering aggregerer heltallsfelt datatypebevisst`() {
        val builder = OppgaveTestDataBuilder(oppgaveTypeNavn = "k9tilbake")
        builder.medOppgaveFeltVerdi(FeltType.FEILUTBETALT_BELØP, "100").lagOgLagre()
        builder.medOppgaveFeltVerdi(FeltType.FEILUTBETALT_BELØP, "200").lagOgLagre()

        val query = OppgaveQuery(
            filtere = listOf(
                byggFilter(FeltType.OPPGAVE_STATUS, EksternFeltverdiOperator.EQUALS, Oppgavestatus.AAPEN.kode)
            ),
            select = listOf(
                AggregertSelectFelt(Aggregeringsfunksjon.SUM, Områder.K9, FeltType.FEILUTBETALT_BELØP.eksternId),
                AggregertSelectFelt(Aggregeringsfunksjon.GJENNOMSNITT, Områder.K9, FeltType.FEILUTBETALT_BELØP.eksternId),
                AggregertSelectFelt(Aggregeringsfunksjon.MIN, Områder.K9, FeltType.FEILUTBETALT_BELØP.eksternId),
                AggregertSelectFelt(Aggregeringsfunksjon.MAKS, Områder.K9, FeltType.FEILUTBETALT_BELØP.eksternId),
            ),
        )

        val resultat = get<OppgaveQueryService>().query(QueryRequest(QueryTilgang.SYSTEM, Områder.K9, query))

        val rad = resultat.single()
        assertThat(rad.aggregeringer.first { it.type == Aggregeringsfunksjon.SUM }.verdi).isEqualTo(300L)
        assertThat(checkNotNull(rad.aggregeringer.first { it.type == Aggregeringsfunksjon.GJENNOMSNITT }.verdi)).isEqualTo(150.0)
        assertThat(rad.aggregeringer.first { it.type == Aggregeringsfunksjon.MIN }.verdi).isEqualTo(100L)
        assertThat(rad.aggregeringer.first { it.type == Aggregeringsfunksjon.MAKS }.verdi).isEqualTo(200L)
    }

    @Test
    fun `queryForGruppering aggregerer timestampfelt datatypebevisst`() {
        val builder = OppgaveTestDataBuilder()
        builder.medOppgaveFeltVerdi(FeltType.MOTTATT_DATO, "2023-05-15T12:30:00").lagOgLagre()
        builder.medOppgaveFeltVerdi(FeltType.MOTTATT_DATO, "2023-05-14T08:15:00").lagOgLagre()

        val query = OppgaveQuery(
            filtere = listOf(
                byggFilter(FeltType.OPPGAVE_STATUS, EksternFeltverdiOperator.EQUALS, Oppgavestatus.AAPEN.kode)
            ),
            select = listOf(
                AggregertSelectFelt(Aggregeringsfunksjon.MIN, Områder.K9, FeltType.MOTTATT_DATO.eksternId),
                AggregertSelectFelt(Aggregeringsfunksjon.MAKS, Områder.K9, FeltType.MOTTATT_DATO.eksternId),
            ),
        )

        val resultat = get<OppgaveQueryService>().query(QueryRequest(QueryTilgang.SYSTEM, Områder.K9, query))

        val rad = resultat.single()
        assertThat(checkNotNull(rad.aggregeringer.first { it.type == Aggregeringsfunksjon.MIN }.verdi)).isInstanceOf<String>().startsWith("2023-05-14 08:15:00")
        assertThat(checkNotNull(rad.aggregeringer.first { it.type == Aggregeringsfunksjon.MAKS }.verdi)).isInstanceOf<String>().startsWith("2023-05-15 12:30:00")
    }

    @Test
    fun `queryForGruppering avviser sum på timestampfelt`() {
        val builder = OppgaveTestDataBuilder()
        builder.medOppgaveFeltVerdi(FeltType.MOTTATT_DATO, "2023-05-15T12:30:00").lagOgLagre()

        val query = OppgaveQuery(
            filtere = listOf(
                byggFilter(FeltType.OPPGAVE_STATUS, EksternFeltverdiOperator.EQUALS, Oppgavestatus.AAPEN.kode)
            ),
            select = listOf(
                AggregertSelectFelt(Aggregeringsfunksjon.SUM, Områder.K9, FeltType.MOTTATT_DATO.eksternId),
            ),
        )

        val exception = assertThrows<IllegalArgumentException> {
            get<OppgaveQueryService>().query(QueryRequest(QueryTilgang.SYSTEM, Områder.K9, query))
        }
        assertThat(exception.message).isNotNull().contains("kun for heltallsfelt")
    }

    private fun queryForOppgave(request: QueryRequest) = get<OppgaveQueryService>().queryForOppgave(request)

    private fun executeQuery(
        request: QueryRequest,
        now: LocalDateTime = LocalDateTime.now()
    ) = get<OppgaveQueryService>().query(request, now)


    private fun lagOppgaveMedPepCache(
        kode6: Boolean = false,
        kode7: Boolean = false,
        egenAnsatt: Boolean = false,
    ): String {
        val eksternId = UUID.randomUUID().toString()
        lagPepCacheFor(eksternId, kode6, kode7, egenAnsatt)

        OppgaveTestDataBuilder()
            .medOppgaveFeltVerdi(FeltType.BEHANDLINGUUID, eksternId)
            .lagOgLagre()
        return eksternId
    }

    private fun lagOppgave(): String {
        val eksternId = UUID.randomUUID().toString()

        OppgaveTestDataBuilder()
            .medOppgaveFeltVerdi(FeltType.BEHANDLINGUUID, eksternId)
            .lagOgLagre()
        return eksternId
    }

    private fun lagPepCacheFor(
        eksternId: String,
        kode6: Boolean = false,
        kode7: Boolean = false,
        egenAnsatt: Boolean = false,
    ) {
        val pepCache = get<PepCacheRepository>()
        val transactionalManager = get<TransactionalManager>()
        transactionalManager.transaction { tx ->
            pepCache.lagre(
                PepCache(
                    eksternId = eksternId,
                    område = Områder.K9,
                    kode6 = kode6,
                    kode7 = kode7,
                    egenAnsatt = egenAnsatt,
                    oppdatert = LocalDateTime.now()
                ), tx
            )
        }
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

    @Test
    fun `sjekker at oppgave-query kan deserialiseres med feltverdi som ikke er array`() {
        val json = """
            {
              "filtere" : [{
                "type" : "feltverdi",
                "område" : null,
                "kode" : "oppgavestatus",
                "operator" : "EQUALS",
                "verdi" : "AAPEN"
              }],
              "select" : [ ],
              "order" : [ ],
              "limit" : 10
            }
        """.trimIndent()

        val om = ObjectMapper().dusseldorfConfigured()
            .enable(SerializationFeature.INDENT_OUTPUT)
            .registerKotlinModule()

        val objectAgain: OppgaveQuery = om.readValue(json, OppgaveQuery::class.java)
        assertThat(objectAgain).isNotNull()
    }

    @Test
    fun `sjekker at oppgave-query serialiserer og deserialiserer AggregertOrderFelt`() {
        val query = OppgaveQuery(
            filtere = listOf(
                byggFilter(FeltType.OPPGAVE_STATUS, EksternFeltverdiOperator.EQUALS, Oppgavestatus.AAPEN.kode)
            ),
            select = listOf(
                EnkelSelectFelt(Områder.K9, "behandlingTypekode"),
                AggregertSelectFelt(Aggregeringsfunksjon.ANTALL),
            ),
            order = listOf(
                EnkelOrderFelt(Områder.K9, "behandlingTypekode", true),
                AggregertOrderFelt(Aggregeringsfunksjon.ANTALL, økende = false),
            )
        )

        val json = LosObjectMapper.instance.writeValueAsString(query)
        val deserialisert = LosObjectMapper.instance.readValue(json, OppgaveQuery::class.java)

        assertThat(deserialisert.order).hasSize(2)
        assertThat(deserialisert.order[0]).isInstanceOf(EnkelOrderFelt::class.java)
        assertThat(deserialisert.order[1]).isInstanceOf(AggregertOrderFelt::class.java)
        val aggregertOrderFelt = deserialisert.order[1] as AggregertOrderFelt
        assertThat(aggregertOrderFelt.funksjon).isEqualTo(Aggregeringsfunksjon.ANTALL)
        assertThat(aggregertOrderFelt.økende).isFalse()
    }

    private fun loggAlleOppgaverMedFelterOgCache() {

        val oppgaveRepository = get<OppgaveRepository>()
        val testRepository = TestRepository()
        val pepCache = get<PepCacheRepository>()

        val transactionalManager = get<TransactionalManager>()
        transactionalManager.transaction { tx ->
            testRepository.hentEksternIdForAlleOppgaver(tx).forEach { eksternId ->
                logger.info("eksternId $eksternId")
                logger.info(
                    "Oppgave: " + oppgaveRepository.hentNyesteOppgaveForEksternId(
                        tx,
                        Områder.K9,
                        eksternId
                    ).felter.joinToString(", ") { it.eksternId + "-" + it.verdi })
                logger.info(
                    "Pep: " + pepCache.hent(Områder.K9, eksternId, tx)
                        ?.run { "kode6-$kode6, kode7-$kode7, egenAnsatt-$egenAnsatt, oppdater-$oppdatert" })
            }
        }
    }

}
