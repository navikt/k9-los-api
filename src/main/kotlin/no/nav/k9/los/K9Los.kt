package no.nav.k9.los

import com.fasterxml.jackson.databind.DeserializationFeature
import com.fasterxml.jackson.databind.PropertyNamingStrategies
import com.fasterxml.jackson.databind.SerializationFeature
import io.github.smiley4.ktoropenapi.OpenApi
import io.github.smiley4.ktoropenapi.config.OpenApiPluginConfig
import io.github.smiley4.ktoropenapi.openApi
import io.github.smiley4.ktoropenapi.route
import io.github.smiley4.ktorswaggerui.swaggerUI
import io.ktor.http.*
import io.ktor.serialization.jackson.*
import io.ktor.server.application.*
import io.ktor.server.auth.*
import io.ktor.server.http.content.*
import io.ktor.server.metrics.micrometer.*
import io.ktor.server.netty.*
import io.ktor.server.plugins.callid.*
import io.ktor.server.plugins.calllogging.*
import io.ktor.server.plugins.contentnegotiation.*
import io.ktor.server.plugins.statuspages.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import io.micrometer.prometheusmetrics.PrometheusConfig
import io.micrometer.prometheusmetrics.PrometheusMeterRegistry
import io.opentelemetry.api.trace.Span
import io.opentelemetry.extension.kotlin.asContextElement
import io.prometheus.client.CollectorRegistry
import io.prometheus.client.exporter.common.TextFormat
import io.prometheus.client.hotspot.DefaultExports
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import no.nav.helse.dusseldorf.ktor.auth.AuthStatusPages
import no.nav.helse.dusseldorf.ktor.auth.allIssuers
import no.nav.helse.dusseldorf.ktor.auth.multipleJwtIssuers
import no.nav.helse.dusseldorf.ktor.core.*
import no.nav.helse.dusseldorf.ktor.health.HealthReporter
import no.nav.helse.dusseldorf.ktor.health.HealthRoute
import no.nav.helse.dusseldorf.ktor.jackson.JacksonStatusPages
import no.nav.helse.dusseldorf.ktor.jackson.dusseldorfConfigured
import no.nav.helse.dusseldorf.ktor.metrics.init
import no.nav.k9.los.domeneadaptere.eventlager.EventlagerApi
import no.nav.k9.los.domeneadaptere.eventmottak.kafka.KafkaConsumerLifecycleService
import no.nav.k9.los.domeneadaptere.eventtiloppgave.EventTilOppgaveAdapter
import no.nav.k9.los.domeneadaptere.eventtiloppgave.HistorikkvaskTjeneste
import no.nav.k9.los.domeneadaptere.k9.refreshk9sakoppgaver.K9sakBehandlingsoppfriskingJobb
import no.nav.k9.los.domeneadaptere.k9.refreshk9sakoppgaver.RefreshK9v3
import no.nav.k9.los.domeneadaptere.statistikk.OppgavestatistikkTjeneste
import no.nav.k9.los.domeneadaptere.statistikk.StatistikkApi
import no.nav.k9.los.driftsmelding.DriftsmeldingerApis
import no.nav.k9.los.driftsmelding.DriftsmeldingerApisNy
import no.nav.k9.los.forvaltning.K9ForvaltningApis
import no.nav.k9.los.infrastruktur.abac.SifAbacPdpUtilgjengeligException
import no.nav.k9.los.infrastruktur.abac.cache.PepCacheService
import no.nav.k9.los.infrastruktur.db.Appversjonsvakt
import no.nav.k9.los.infrastruktur.db.DB_AWARE_PARALLELISM
import no.nav.k9.los.infrastruktur.db.migrate
import no.nav.k9.los.infrastruktur.jobbplanlegger.Jobbplanlegger
import no.nav.k9.los.infrastruktur.jobbplanlegger.PlanlagtJobb
import no.nav.k9.los.infrastruktur.jobbplanlegger.Tidsvindu
import no.nav.k9.los.infrastruktur.metrikker.EventlagerNokkeltallPrometheusCollector
import no.nav.k9.los.infrastruktur.rest.OmrådeUrlSegment
import no.nav.k9.los.infrastruktur.rest.områdeApi
import no.nav.k9.los.infrastruktur.utils.IkkeImplementertException
import no.nav.k9.los.innloggetbruker.InnloggetBrukerApi
import no.nav.k9.los.innloggetbruker.InnloggetBrukerApiNy
import no.nav.k9.los.innloggetbruker.InnloggetBrukersOmråderApi
import no.nav.k9.los.ko.KøpåvirkendeHendelse
import no.nav.k9.los.ko.OppgaveKoApis
import no.nav.k9.los.ko.OppgaveKoAvdelingslederApisNy
import no.nav.k9.los.ko.OppgaveKoSaksbehandlerApisNy
import no.nav.k9.los.lagretsok.LagretSøkApi
import no.nav.k9.los.lagretsok.LagretSøkApiNy
import no.nav.k9.los.nøkkeltall.K9NøkkeltallApis
import no.nav.k9.los.nøkkeltall.AvdelingslederNøkkeltallApis
import no.nav.k9.los.nøkkeltall.SaksbehandlerNøkkeltallApi
import no.nav.k9.los.nøkkeltall.avdelingsleder.inngangogferdigstilte.InngangOgFerdigstilteService
import no.nav.k9.los.nøkkeltall.avdelingsleder.statusfordeling.StatusFordelingService
import no.nav.k9.los.nøkkeltall.saksbehandler.nyeogferdigstilte.K9NyeOgFerdigstilteApi
import no.nav.k9.los.nøkkeltall.saksbehandler.nyeogferdigstilte.K9NyeOgFerdigstilteService
import no.nav.k9.los.nøkkeltall.saksbehandler.nyeogferdigstilte.NyeOgFerdigstilteService
import no.nav.k9.los.oppgavedefinisjon.omraade.Områder
import no.nav.k9.los.oppgaveuthenting.query.OppgaveQueryApis
import no.nav.k9.los.oppgaveuthenting.query.OppgaveQueryApisNy
import no.nav.k9.los.reservasjon.ReservasjonAdminApiNy
import no.nav.k9.los.reservasjon.ReservasjonApis
import no.nav.k9.los.reservasjon.ReservasjonApisNy
import no.nav.k9.los.saksbehandleradmin.SaksbehandlerAdminApis
import no.nav.k9.los.saksbehandleradmin.SaksbehandlerAdminApisNy
import no.nav.k9.los.sisteoppgaver.SisteOppgaverApi
import no.nav.k9.los.sisteoppgaver.SisteOppgaverApiNy
import no.nav.k9.los.søkeboks.K9SøkeboksApi
import no.nav.k9.los.søkeboks.SøkeboksApiNy
import no.nav.k9.los.tjenester.mock.localSetup
import no.nav.k9.los.tjenester.mock.TestdataTjeneste
import no.nav.k9.los.tjenester.mock.testdataApi
import no.nav.k9.los.uttrekk.UttrekkApi
import no.nav.k9.los.uttrekk.UttrekkApiNy
import no.nav.k9.los.uttrekk.UttrekkJobb
import org.koin.core.Koin
import org.koin.core.qualifier.named
import org.koin.ktor.ext.getKoin
import org.koin.ktor.plugin.Koin
import java.time.Duration
import java.util.*
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import no.nav.k9.los.domeneadaptere.eventtiloppgave.avp.AvpOmrådesetup as AvpOmrådesetup
import no.nav.k9.los.domeneadaptere.eventtiloppgave.k9.K9Områdesetup as K9Områdesetup
import no.nav.k9.los.domeneadaptere.eventtiloppgave.ung.UngOmrådesetup as UngOmrådesetup

fun main(args: Array<String>): Unit = EngineMain.main(args)

fun Application.k9Los() {
    val appId = environment.config.id()
    logProxyProperties()
    DefaultExports.initialize()

    val configuration = Configuration(environment.config)
    val issuers = configuration.issuers()

    install(Koin) {
        modules(selectModulesBasedOnProfile(this@k9Los, config = configuration))
    }

    val koin = getKoin()
    val appversjonsvakt = koin.get<Appversjonsvakt>()

    try {
        appversjonsvakt.taOverHvisTabellFinnes()
    } catch (e: Exception) {
        log.warn("Klarte ikke å ta over som aktiv appversjon før migrering", e)
    }
    migrate(configuration)
    appversjonsvakt.taOver()
    koin.get<K9Områdesetup>().setup()
    koin.get<AvpOmrådesetup>().setup()
    koin.get<UngOmrådesetup>().setup()

    koin.get<EventlagerNokkeltallPrometheusCollector>()

    konfigurerJobber(koin, configuration)

    install(Authentication) {
        multipleJwtIssuers(issuers)
    }

    install(ContentNegotiation) {
        jackson {
            dusseldorfConfigured()
                .setPropertyNamingStrategy(PropertyNamingStrategies.LOWER_CAMEL_CASE)
                .configure(SerializationFeature.WRITE_DURATIONS_AS_TIMESTAMPS, false)
                .configure(DeserializationFeature.ACCEPT_SINGLE_VALUE_AS_ARRAY, true)
        }
    }

    install(StatusPages) {
        DefaultStatusPages()
        JacksonStatusPages()
        AuthStatusPages()
        exception<SifAbacPdpUtilgjengeligException> { call, _ ->
            call.respond(HttpStatusCode.ServiceUnavailable, "Tidsavbrudd mot sif-abac-pdp")
        }
        exception<IkkeImplementertException> { call, e ->
            call.respond(HttpStatusCode.NotImplemented, e.message)
        }
    }

    // må se på om dette skal settes opp med Jobbplanlegger oppstartsjobb
    val refreshOppgaveV3Jobb = with(
        RefreshK9v3(
            refreshK9v3Tjeneste = koin.get()
        )
    ) { start(koin.get<Channel<KøpåvirkendeHendelse>>(named("KøpåvirkendeHendelseChannel"))) }


    val kafkaConsumerLifecycleService = koin.getOrNull<KafkaConsumerLifecycleService>()

    monitor.subscribe(ApplicationStopping) {
        if (kafkaConsumerLifecycleService != null) {
            log.info("Stopper kafka-consumere.")
            kafkaConsumerLifecycleService.stop()
            log.info("Kafka-consumere stoppet.")
        }
        log.info("Stopper pipeline")
        refreshOppgaveV3Jobb.cancel()
    }

    OppgavestatistikkTjeneste(
        publishere = koin.get(),
        transactionalManager = koin.get(),
        statistikkRepository = koin.get(),
        pepCacheRepository = koin.get(),
        appversjonsvakt = koin.get(),
        eventRepository = koin.get(),
    )

    install(CallLogging) {
        correlationIdAndRequestIdInMdc()
        logRequests()
    }

    val prometheusMeterRegistry = PrometheusMeterRegistry(PrometheusConfig.DEFAULT)

    install(MicrometerMetrics) {
        init(appId)
        registry = prometheusMeterRegistry
    }
    routing {
        get("/metrics") {
            val metrics = CollectorRegistry.defaultRegistry.metricFamilySamples()
            call.respondTextWriter(ContentType.parse(TextFormat.CONTENT_TYPE_004)) {
                this.write("# Default registry starter her\n")
                TextFormat.write004(this, metrics)
                this.write("# Prometheus registry starter her\n")
                this.write(prometheusMeterRegistry.scrape())
            }
        }
        DefaultProbeRoutes()
        HealthRoute(healthService = koin.get())

        HealthReporter(
            app = appId,
            healthService = koin.get(),
            frequency = Duration.ofMinutes(1)
        )

        val profil = koin.get<KoinProfile>()
        if (profil.kjørerUtenforNais) {
            api(eksponerSwagger = true)
            if (profil == KoinProfile.LOCAL) {
                testdataApi(
                    TestdataTjeneste(koin.get(), koin.get(), koin.get(), koin.get(), koin.get(), koin.get())
                )
            }
        } else {
            authenticate(*issuers.allIssuers()) {
                api(eksponerSwagger = false)
            }
        }

        static("static") {
            resources("static/css")
            resources("static/js")
        }
    }


    intercept(ApplicationCallPipeline.Monitoring) {
        call.request.log()
    }

    install(CallId) {
        fromXCorrelationIdHeader()
    }

    install(OpenApi) {
        k9LosOpenApiConfig()
    }
}

internal fun OpenApiPluginConfig.k9LosOpenApiConfig() {
    spec("forvaltning") {
        info {
            title = "Los forvaltnings-API"
            description = "Forvaltningsendepunkter for drift og administrasjon av K9 Los."
        }
    }
    spec("frontend") {
        info {
            title = "Los frontend/backend-API"
            description = "Kontrakten mellom frontend og backend med flerområdestøtte."
        }
    }
}

private fun Route.api(eksponerSwagger: Boolean) {
    if (eksponerSwagger) {
        route("openapi.json") { openApi("frontend") }
        get("/") { call.respondRedirect("/swagger") }
        route("swagger") {
            swaggerUI(
                mapOf(
                    "Frontend" to "/openapi.json",
                    "Forvaltning" to "/k9/los/api/openapi.json",
                )
            )
        }
    }
    legacyApi()
    flerområdeApi()
}

private fun Route.legacyApi() {
    route("k9/los/api", {
        specName = "forvaltning"
    }) {
        områdeApi(Områder.K9) {
            route("openapi.json") { openApi("forvaltning") }
            route("/forvaltning") {
                K9ForvaltningApis()
                route("eventlager") { EventlagerApi() }
                route("statistikk") { StatistikkApi() }
            }
        }
    }
    route("api", { hidden = true }) {
        områdeApi(Områder.K9) {
            route("driftsmeldinger") { DriftsmeldingerApis() }
            route("saksbehandler") {
                route("oppgaver") { ReservasjonApis() }
            }
            route("avdelingsleder") { SaksbehandlerAdminApis() }

            InnloggetBrukerApi()

            route("ny-oppgavestyring") {
                route("ko") { OppgaveKoApis() }
                route("oppgave") { OppgaveQueryApis() }
                route("sok") { K9SøkeboksApi() }
                route("nokkeltall") { K9NøkkeltallApis() }
                route("siste-oppgaver") { SisteOppgaverApi() }
                route("nye-og-ferdigstilte") { K9NyeOgFerdigstilteApi() }
                route("lagret-sok") { LagretSøkApi() }
                route("uttrekk") { UttrekkApi() }
            }
        }
    }
}

private fun Route.flerområdeApi() {
    route("api/fleromrade", {
        specName = "frontend"
    }) {
        route("innlogget-bruker/omrader", { tags("Innlogget bruker") }) { InnloggetBrukersOmråderApi() }

        route({
            request {
                pathParameter<OmrådeUrlSegment>("omrade") {
                    description = "Området operasjonen gjelder"
                    required = true
                }
            }
        }) {
            områdeApi {
                route("innlogget-bruker", { tags("Innlogget bruker") }) { InnloggetBrukerApiNy() }
                route("driftsmeldinger", { tags("Driftsmelding") }) { DriftsmeldingerApisNy() }

                route("saksbehandler") {
                    route("sok", { tags("Saksbehandler / Søkeboks") }) { SøkeboksApiNy() }
                    route("oppgaveko", { tags("Saksbehandler / Oppgavekøer") }) { OppgaveKoSaksbehandlerApisNy() }
                    route("reservasjoner", { tags("Saksbehandler / Reservasjoner") }) { ReservasjonApisNy() }
                    route("siste-oppgaver", { tags("Saksbehandler / Siste oppgaver") }) { SisteOppgaverApiNy() }
                    route("nokkeltall", { tags("Saksbehandler / Nøkkeltall") }) { SaksbehandlerNøkkeltallApi() }
                }

                route("avdelingsleder") {
                    route("saksbehandler-admin", { tags("Avdelingsleder / Saksbehandler admin") }) { SaksbehandlerAdminApisNy() }
                    route("reservasjon-admin", { tags("Avdelingsleder / Reservasjoner") }) { ReservasjonAdminApiNy() }
                    route("oppgaveko", { tags("Avdelingsleder / Oppgavekøer") }) { OppgaveKoAvdelingslederApisNy() }
                    route("nokkeltall", { tags("Avdelingsleder / Nøkkeltall") }) { AvdelingslederNøkkeltallApis() }
                    route("lagret-sok", { tags("Avdelingsleder / Lagrede søk") }) { LagretSøkApiNy() }
                    route("uttrekk", { tags("Avdelingsleder / Uttrekk") }) { UttrekkApiNy() }
                    route("query", { tags("Avdelingsleder / Query") }) { OppgaveQueryApisNy() }
                }
            }
        }
    }
}

fun Application.konfigurerJobber(koin: Koin, configuration: Configuration) {
    val historikkvaskTjeneste = koin.get<HistorikkvaskTjeneste>()
    val eventTilOppgaveAdapter = koin.get<EventTilOppgaveAdapter>()

    val oppgavestatistikkTjeneste = koin.get<OppgavestatistikkTjeneste>()

    val pepCacheService = koin.get<PepCacheService>()
    val statusFordelingService = koin.get<StatusFordelingService>()
    val inngangOgFerdigstilteService = koin.get<InngangOgFerdigstilteService>()
    val dagensTallService = koin.get<no.nav.k9.los.nøkkeltall.avdelingsleder.dagenstall.K9DagensTallService>()
    val perEnhetService =
        koin.get<no.nav.k9.los.nøkkeltall.avdelingsleder.ferdigstilteperenhet.K9FerdigstiltePerEnhetService>()
    val nyeOgFerdigstilteService = koin.get<K9NyeOgFerdigstilteService>()
    val nyeOgFerdigstilteOmrådeservice = koin.get<NyeOgFerdigstilteService>()
    val uttrekkJobb = koin.get<UttrekkJobb>()

    val k9sakBehandlingsoppfriskingJobb = K9sakBehandlingsoppfriskingJobb(
        reservasjonRepository = koin.get(),
        refreshK9v3Tjeneste = koin.get(),
        refreshOppgaveChannel = koin.get<Channel<UUID>>(named("oppgaveRefreshChannel")),
    )

    val høyPrioritet = 0
    val mediumPrioritet = 5
    val lavPrioritet = 10
    val utvidetArbeidstid = Tidsvindu.hverdager(5, 20)
    val heleTiden = Tidsvindu.alleDager()

    val planlagteJobber = buildSet {
        if (configuration.migreringEtterOppstart) {
            add(
                PlanlagtJobb.Oppstart(
                    navn = "FlywayMigrering",
                    prioritet = 0,
                ) {
                    migrate(configuration)
                }
            )
        }

        if (configuration.koinProfile.kjørerUtenforNais) {
            add(
                PlanlagtJobb.Oppstart(
                    navn = "Testdata",
                    prioritet = 2,
                ) {
                    // Midlertidig for VERDIKJEDE: e2e-testene i k9-verdikjede forventer testsaksbehandlerne.
                    // Kan begrenses til LOCAL når testene ikke lenger er avhengige av dem.
                    localSetup.initSaksbehandlere()
                    if (configuration.koinProfile == KoinProfile.LOCAL) {
                        localSetup.initK9Punsjoppgaver(0)
                        localSetup.initK9Tilbakeoppgaver(0)
                        localSetup.initK9Klageoppgaver(0)
                        localSetup.initK9SakOppgaver(0)
                        localSetup.initAktivitetspengeroppgaver(0)
                        // Ikke støttet inntil videre
                        // localSetup.initAktivitetspengerKlageoppgaver(0)
                        localSetup.initAktivitetspengerTilbakeoppgaver(0)
                        localSetup.initUngoppgaver(0)
                        // Ikke støttet inntil videre
                        // localSetup.initUngKlageoppgaver(0)
                        localSetup.initUngTilbakeoppgaver(0)
                    }
                })
        }

        // Hyppig oppdatering i arbeidstiden
        add(
            PlanlagtJobb.Periodisk(
                navn = "PepCacheOppdatererArbeidstid",
                prioritet = lavPrioritet,
                intervall = 5.seconds,
                tidsvindu = utvidetArbeidstid,
                startForsinkelse = 1.minutes
            ) {
                pepCacheService.oppdaterCacheForÅpneOgVentendeOppgaverEldreEnn()
            }
        )

        add(
            PlanlagtJobb.Periodisk(
                navn = "oppgaveVaktmester",
                prioritet = lavPrioritet,
                intervall = 1.minutes,
                tidsvindu = heleTiden,
                startForsinkelse = 1.minutes
            ) {
                eventTilOppgaveAdapter.spillAvBehandlingProsessEventer()
            }
        )

        add(
            PlanlagtJobb.Periodisk(
                navn = "HistorikkvaskVaktmester",
                prioritet = lavPrioritet,
                intervall = 1.minutes,
                tidsvindu = heleTiden,
                startForsinkelse = 1.minutes
            ) {
                historikkvaskTjeneste.kjørHistorikkvask()
            }
        )

        add(
            PlanlagtJobb.Periodisk(
                navn = "Oppgavestatistikksender",
                prioritet = lavPrioritet,
                intervall = 1.minutes,
                tidsvindu = heleTiden,
                startForsinkelse = 1.minutes
            ) {
                oppgavestatistikkTjeneste.spillAvUsendtStatistikk()
            }
        )

        // Sjeldnere oppdatering utenfor arbeidstiden
        add(
            PlanlagtJobb.Periodisk(
                navn = "PepCacheOppdatererUtenforArbeidstid",
                prioritet = lavPrioritet,
                intervall = 30.seconds,
                tidsvindu = utvidetArbeidstid.komplement(),
                startForsinkelse = 1.minutes
            ) {
                pepCacheService.oppdaterCacheForÅpneOgVentendeOppgaverEldreEnn()
            }
        )

        add(
            PlanlagtJobb.Oppstart(
                navn = "StatusFordelingOppstart",
                prioritet = mediumPrioritet,
            ) {
                Områder.entries.forEach { område ->
                    statusFordelingService.oppdaterCache(område, kode6 = false)
                }
            }
        )

        add(
            PlanlagtJobb.Oppstart(
                navn = "DagensTallOppstart",
                prioritet = mediumPrioritet,
            ) {
                dagensTallService.oppdaterCache(this)
            }
        )

        add(
            PlanlagtJobb.Oppstart(
                navn = "InngangOgFerdigstilteAktivitetspengerOppstart",
                prioritet = mediumPrioritet,
            ) {
                inngangOgFerdigstilteService.oppdaterCache(Områder.AKTIVITETSPENGER, this)
            }
        )

        add(
            PlanlagtJobb.Oppstart(
                navn = "InngangOgFerdigstilteUngOppstart",
                prioritet = mediumPrioritet,
            ) {
                inngangOgFerdigstilteService.oppdaterCache(Områder.UNGDOMSPROGRAMYTELSEN, this)
            }
        )

        add(
            PlanlagtJobb.Oppstart(
                navn = "PerEnhetOppstart",
                prioritet = mediumPrioritet,
            ) {
                perEnhetService.oppdaterCache(this)
            }
        )

        add(
            PlanlagtJobb.Oppstart(
                navn = "NyeOgFerdigstilteOppstart",
                prioritet = mediumPrioritet,
            ) {
                nyeOgFerdigstilteService.oppdaterCache(this)
            }
        )

        add(
            PlanlagtJobb.Oppstart(
                navn = "NyeOgFerdigstilteAktivitetspengerOppstart",
                prioritet = mediumPrioritet,
            ) {
                nyeOgFerdigstilteOmrådeservice.oppdaterCache(Områder.AKTIVITETSPENGER, this)
            }
        )

        add(
            PlanlagtJobb.Oppstart(
                navn = "NyeOgFerdigstilteUngOppstart",
                prioritet = mediumPrioritet,
            ) {
                nyeOgFerdigstilteOmrådeservice.oppdaterCache(Områder.UNGDOMSPROGRAMYTELSEN, this)
            }
        )

        add(
            PlanlagtJobb.TimeJobb(
                navn = "StatusFordelingOppdaterer",
                prioritet = lavPrioritet,
                tidsvindu = utvidetArbeidstid,
                minutter = (0..55 step 5).toList(),
            ) {
                Områder.entries.forEach { område ->
                    statusFordelingService.oppdaterCache(område, kode6 = false)
                }
            }
        )

        add(
            PlanlagtJobb.TimeJobb(
                navn = "DagensTallOppdaterer",
                prioritet = lavPrioritet,
                tidsvindu = Tidsvindu.alleDager(),
                minutter = listOf(0),
            ) {
                dagensTallService.oppdaterCache(this)
            }
        )

        add(
            PlanlagtJobb.TimeJobb(
                navn = "InngangOgFerdigstilteAktivitetspengerOppdaterer",
                prioritet = lavPrioritet,
                tidsvindu = Tidsvindu.alleDager(),
                minutter = listOf(0),
            ) {
                inngangOgFerdigstilteService.oppdaterCache(Områder.AKTIVITETSPENGER, this)
            }
        )

        add(
            PlanlagtJobb.TimeJobb(
                navn = "InngangOgFerdigstilteUngOppdaterer",
                prioritet = lavPrioritet,
                tidsvindu = Tidsvindu.alleDager(),
                minutter = listOf(0),
            ) {
                inngangOgFerdigstilteService.oppdaterCache(Områder.UNGDOMSPROGRAMYTELSEN, this)
            }
        )

        add(
            PlanlagtJobb.TimeJobb(
                navn = "PerEnhetOppdaterer",
                prioritet = lavPrioritet,
                tidsvindu = Tidsvindu.alleDager(),
                minutter = listOf(0),
            ) {
                perEnhetService.oppdaterCache(this)
            }
        )

        add(
            PlanlagtJobb.TimeJobb(
                navn = "NyeOgFerdigstilteOppdaterer",
                prioritet = lavPrioritet,
                tidsvindu = Tidsvindu.alleDager(),
                minutter = listOf(0),
            ) {
                nyeOgFerdigstilteService.oppdaterCache(this)
            }
        )

        add(
            PlanlagtJobb.TimeJobb(
                navn = "NyeOgFerdigstilteAktivitetspengerOppdaterer",
                prioritet = lavPrioritet,
                tidsvindu = Tidsvindu.alleDager(),
                minutter = listOf(0),
            ) {
                nyeOgFerdigstilteOmrådeservice.oppdaterCache(Områder.AKTIVITETSPENGER, this)
            }
        )

        add(
            PlanlagtJobb.TimeJobb(
                navn = "NyeOgFerdigstilteUngOppdaterer",
                prioritet = lavPrioritet,
                tidsvindu = Tidsvindu.alleDager(),
                minutter = listOf(0),
            ) {
                nyeOgFerdigstilteOmrådeservice.oppdaterCache(Områder.UNGDOMSPROGRAMYTELSEN, this)
            }
        )

        add(
            PlanlagtJobb.TimeJobb(
                navn = "K9sakBehandlingsoppfriskingJobb",
                prioritet = lavPrioritet,
                tidsvindu = Tidsvindu.hverdagerOgLørdag(5, 6),
                minutter = listOf(3), // vilkårlig valgt minutt tidlig i timen 5-6
            ) {
                k9sakBehandlingsoppfriskingJobb.utfør()
            }
        )

        add(
            PlanlagtJobb.Periodisk(
                navn = "RyddOppUttrekkJobb",
                prioritet = lavPrioritet,
                tidsvindu = heleTiden,
                startForsinkelse = 0.seconds,
                intervall = 10.minutes
            ) {
                uttrekkJobb.ryddOppUttrekk()
            }
        )

        add(
            PlanlagtJobb.Periodisk(
                navn = "KjørUttrekkJobb",
                prioritet = lavPrioritet,
                tidsvindu = heleTiden,
                startForsinkelse = 10.seconds,
                intervall = 10.seconds
            ) {
                uttrekkJobb.kjørAlleUttrekkSomIkkeHarKjørt()
            }
        )

    }

    val jobbplanlegger = Jobbplanlegger(
        innkommendeJobber = planlagteJobber,
        coroutineContext = Dispatchers.IO.limitedParallelism(DB_AWARE_PARALLELISM) + Span.current().asContextElement(),
    )

    monitor.subscribe(ApplicationStarted) {
        jobbplanlegger.start()
    }

    monitor.subscribe(ApplicationStopping) {
        jobbplanlegger.stopp()
    }
}
