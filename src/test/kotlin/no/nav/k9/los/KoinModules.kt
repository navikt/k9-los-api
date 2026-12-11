package no.nav.k9.los

import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.channels.Channel
import no.nav.k9.los.domeneadaptere.eventtiloppgave.k9.K9Områdesetup
import no.nav.k9.los.domeneadaptere.avstemming.k9.AvstemmingsTjeneste
import no.nav.k9.los.domeneadaptere.eventmottak.FeilRekkefølgeSjekker
import no.nav.k9.los.domeneadaptere.eventlager.EventRepository
import no.nav.k9.los.domeneadaptere.eventmottak.k9.klage.K9KlageEventHandler
import no.nav.k9.los.domeneadaptere.eventmottak.k9.punsj.K9PunsjEventHandler
import no.nav.k9.los.domeneadaptere.eventmottak.k9.sak.K9SakEventHandler
import no.nav.k9.los.domeneadaptere.eventmottak.k9.tilbakekrav.K9TilbakeEventHandler
import no.nav.k9.los.domeneadaptere.eventmottak.ung.sak.UngSakEventHandler
import no.nav.k9.los.domeneadaptere.eventmottak.ung.tilbake.UngTilbakeEventHandler
import no.nav.k9.los.domeneadaptere.eventtiloppgave.EventBeriker
import no.nav.k9.los.domeneadaptere.eventtiloppgave.EventTilOppgaveAdapter
import no.nav.k9.los.domeneadaptere.eventtiloppgave.HistorikkvaskTjeneste
import no.nav.k9.los.domeneadaptere.eventtiloppgave.OppgaveOppdatertHandler
import no.nav.k9.los.domeneadaptere.eventtiloppgave.avp.AvpOmrådesetup as AktOmrådesetup
import no.nav.k9.los.domeneadaptere.eventtiloppgave.ung.UngOmrådesetup as UpyOmrådesetup
import no.nav.k9.los.domeneadaptere.eventtiloppgave.k9.klagetillos.beriker.K9KlageBerikerInterfaceKludge
import no.nav.k9.los.domeneadaptere.eventtiloppgave.k9.klagetillos.beriker.K9KlageBerikerKlientLocal
import no.nav.k9.los.domeneadaptere.eventtiloppgave.k9.saktillos.beriker.K9SakSystemKlientInterfaceKludge
import no.nav.k9.los.domeneadaptere.eventtiloppgave.k9.saktillos.beriker.K9SakSystemKlientLocal
import no.nav.k9.los.domeneadaptere.k9.refreshk9sakoppgaver.RefreshK9v3Tjeneste
import no.nav.k9.los.domeneadaptere.k9.refreshk9sakoppgaver.restklient.IK9SakService
import no.nav.k9.los.domeneadaptere.k9.refreshk9sakoppgaver.restklient.K9SakServiceLocal
import no.nav.k9.los.domeneadaptere.statistikk.k9.K9KlageOppgaveTilDVHMapper
import no.nav.k9.los.domeneadaptere.statistikk.k9.K9SakOppgaveTilDVHMapper
import no.nav.k9.los.domeneadaptere.statistikk.OppgavestatistikkTjeneste
import no.nav.k9.los.domeneadaptere.statistikk.StatistikkPublishere
import no.nav.k9.los.domeneadaptere.statistikk.StatistikkRepository
import no.nav.k9.los.driftsmelding.DriftsmeldingRepository
import no.nav.k9.los.forvaltning.ForvaltningRepository
import no.nav.k9.los.infrastruktur.abac.*
import no.nav.k9.los.infrastruktur.abac.cache.PepCacheRepository
import no.nav.k9.los.infrastruktur.abac.cache.PepCacheService
import no.nav.k9.los.infrastruktur.azuregraph.AzureGraphServiceLocal
import no.nav.k9.los.infrastruktur.azuregraph.IAzureGraphService
import no.nav.k9.los.infrastruktur.db.Appversjonsvakt
import no.nav.k9.los.infrastruktur.db.TransactionalManager
import no.nav.k9.los.infrastruktur.metrikker.EventlagerNokkeltallRepository
import no.nav.k9.los.infrastruktur.pdl.IPdlService
import no.nav.k9.los.infrastruktur.pdl.PdlServiceLocal
import no.nav.k9.los.innloggetbruker.InnloggetBrukerTjeneste
import no.nav.k9.los.ko.KøpåvirkendeHendelse
import no.nav.k9.los.ko.OppgaveKoTjeneste
import no.nav.k9.los.ko.db.OppgaveKoRepository
import no.nav.k9.los.lagretsok.LagretSøkRepository
import no.nav.k9.los.lagretsok.LagretSøkTjeneste
import no.nav.k9.los.nøkkeltall.avdelingsleder.dagenstall.K9DagensTallService
import no.nav.k9.los.nøkkeltall.avdelingsleder.ferdigstilteperenhet.K9FerdigstiltePerEnhetService
import no.nav.k9.los.nøkkeltall.avdelingsleder.status.K9StatusService
import no.nav.k9.los.nøkkeltall.avdelingsleder.statusfordeling.K9StatusFordelingService
import no.nav.k9.los.nøkkeltall.saksbehandler.nyeogferdigstilte.K9NyeOgFerdigstilteService
import no.nav.k9.los.oppgavedefinisjon.feltdefinisjon.FeltdefinisjonRepository
import no.nav.k9.los.oppgavedefinisjon.feltdefinisjon.FeltdefinisjonTjeneste
import no.nav.k9.los.oppgavedefinisjon.omraade.OmrådeRepository
import no.nav.k9.los.oppgavedefinisjon.omraade.Områder
import no.nav.k9.los.oppgavedefinisjon.oppgavetype.OppgavetypeRepository
import no.nav.k9.los.oppgavedefinisjon.oppgavetype.OppgavetypeTjeneste
import no.nav.k9.los.oppgavemottak.AktivOgPartisjonertOppgaveAjourholdTjeneste
import no.nav.k9.los.oppgavemottak.OppgaveV3Repository
import no.nav.k9.los.oppgavemottak.OppgaveV3Tjeneste
import no.nav.k9.los.oppgavemottak.PartisjonertOppgaveRepository
import no.nav.k9.los.oppgavemottak.feltutlederforlagring.GyldigeFeltutledere
import no.nav.k9.los.oppgaveuthenting.OppgaveRepository
import no.nav.k9.los.oppgaveuthenting.enkeltoppslag.*
import no.nav.k9.los.oppgaveuthenting.query.OppgaveQueryService
import no.nav.k9.los.oppgaveuthenting.query.db.OppgaveQueryRepository
import no.nav.k9.los.oppgaveuthenting.sammendrag.OppgaveSammendragDtoBuilder
import no.nav.k9.los.reservasjon.ReservasjonApisTjeneste
import no.nav.k9.los.reservasjon.ReservasjonV3DtoBuilder
import no.nav.k9.los.reservasjon.ReservasjonV3Repository
import no.nav.k9.los.reservasjon.ReservasjonV3Tjeneste
import no.nav.k9.los.saksbehandleradmin.SaksbehandlerAdminTjeneste
import no.nav.k9.los.saksbehandleradmin.SaksbehandlerRepository
import no.nav.k9.los.saksbehandleradmin.TestSaksbehandlerRepository
import no.nav.k9.los.sisteoppgaver.SisteOppgaverRepository
import no.nav.k9.los.sisteoppgaver.SisteOppgaverTjeneste
import no.nav.k9.los.søkeboks.K9SøkeboksTjeneste
import no.nav.k9.los.søkeboks.Oppgavesøkere
import no.nav.k9.los.søkeboks.SøkeboksTjeneste
import no.nav.k9.los.søkeboks.aktivitetspenger.AktivitetspengerOppgavesøk
import no.nav.k9.los.søkeboks.k9.K9Oppgavesøk
import no.nav.k9.los.søkeboks.ung.UngOppgavesøk
import no.nav.k9.los.uttrekk.UttrekkCsvGenerator
import no.nav.k9.los.uttrekk.UttrekkJobb
import no.nav.k9.los.uttrekk.UttrekkRepository
import no.nav.k9.los.uttrekk.UttrekkTjeneste
import org.koin.core.module.Module
import org.koin.core.qualifier.named
import org.koin.dsl.module
import java.time.Clock
import java.util.*
import javax.sql.DataSource

fun buildAndTestConfig(dataSource: DataSource, pepClient: IPepClient = PepClientLocal()): Module = module {

    val config = mockk<Configuration>()
    every { config.koinProfile } returns KoinProfile.LOCAL
    every { config.k9FrontendUrl() } returns "http://localhost:9000"
    every { config.k9PunsjFrontendUrl() } returns "http://localhost:8080"
    every { config.aktivitetspengerFrontendUrl() } returns "http://localhost:9005"
    every { config.ungdomsprogramytelsenFrontendUrl() } returns "http://localhost:9006"

    single { KoinProfile.LOCAL }

    single(named("oppgaveKøOppdatert")) {
        Channel<UUID>(Channel.UNLIMITED)
    }
    single(named("oppgaveRefreshChannel")) {
        Channel<UUID>(Channel.UNLIMITED)
    }
    single(named("KøpåvirkendeHendelseChannel")) {
        Channel<KøpåvirkendeHendelse>(Channel.UNLIMITED)
    }
    single(named("statistikkRefreshChannel")) {
        Channel<Boolean>(Channel.CONFLATED)
    }

    single {
        K9SakServiceLocal() as IK9SakService
    }

    single { PepCacheRepository(dataSource) }
    single {
        PepCacheService(
            pepClient = get(),
            pepCacheRepository = get(),
            transactionalManager = get(),
            appversjonsvakt = get(),
        )
    }

    single { dataSource }
    single<Clock> { Clock.systemDefaultZone() }

    single { DriftsmeldingRepository(get()) }

    single {
        SaksbehandlerRepository(
            dataSource = get(),
            transactionalManager = get(),
            områdeRepository = get(),
        )
    }

    single {
        TestSaksbehandlerRepository(
            dataSource = get(),
            områdeRepository = get(),
        )
    }

    single { InnloggetBrukerTjeneste(get(), get(), get(), get()) }

    single {
        GyldigeFeltutledere(
            saksbehandlerRepository = get()
        )
    }

    single {
        config
    }

    single {
        PdlServiceLocal() as IPdlService
    }
    single {
        AzureGraphServiceLocal(
        ) as IAzureGraphService
    }
    // Repository- og tjenestetester representerer ikke en autentisert request.
    // Tester som dekker PepClient oppretter klienten med PDP-adapterne de trenger.
    single { pepClient }

    single { TransactionalManager(dataSource = get()) }
    single { Appversjonsvakt(dataSource = get()) }

    single {
        K9SakEventHandler(
            transactionalManager = get(),
            eventTilOppgaveAdapter = get(),
            eventRepository = get(),
        )
    }

    single {
        K9KlageEventHandler(
            transactionalManager = get(),
            oppgaveAdapter = get(),
            eventRepository = get(),
        )
    }

    single {
        K9TilbakeEventHandler(
            transactionalManager = get(),
            oppgaveAdapter = get(),
            eventRepository = get(),
        )
    }

    single {
        K9PunsjEventHandler(
            transactionalManager = get(),
            oppgaveAdapter = get(),
            eventRepository = get(),
        )
    }

    single {
        EventRepository(
            dataSource = get(),
            appversjonsvakt = get(),
        )
    }

    single {
        EventlagerNokkeltallRepository(dataSource = get())
    }

    single {
        SaksbehandlerAdminTjeneste(
            transactionalManager = get(),
            saksbehandlerRepository = get(),
            oppgaveKøV3Repository = get(),
            lagretSøkTjeneste = get(),
            uttrekkTjeneste = get(),
            reservasjonV3Tjeneste = get(),
        )
    }

    single { FeltdefinisjonRepository(områdeRepository = get()) }
    single { OmrådeRepository(dataSource = get()) }
    single(createdAtStart = true) {
        K9Områdesetup(
            områdeRepository = get(),
            feltdefinisjonTjeneste = get(),
            oppgavetypeTjeneste = get(),
            config = get(),
        )
    }
    single {
        AktOmrådesetup(
            områdeRepository = get(),
            feltdefinisjonTjeneste = get(),
            oppgavetypeTjeneste = get(),
            frontendUrl = config.aktivitetspengerFrontendUrl(),
        )
    }
    single {
        UpyOmrådesetup(
            områdeRepository = get(),
            feltdefinisjonTjeneste = get(),
            oppgavetypeTjeneste = get(),
            frontendUrl = config.ungdomsprogramytelsenFrontendUrl(),
        )
    }
    single {
        UngSakEventHandler(
            eventRepository = get(),
            transactionalManager = get(),
            eventTilOppgaveAdapter = get()
        )
    }
    single {
        UngTilbakeEventHandler(
            eventRepository = get(),
            transactionalManager = get(),
            eventTilOppgaveAdapter = get(),
        )
    }
    single {
        OppgavetypeRepository(
            dataSource = get(),
            feltdefinisjonRepository = get(),
            områdeRepository = get(),
            gyldigeFeltutledere = get()
        )
    }
    single { OppgaveV3Repository(dataSource = get(), oppgavetypeRepository = get()) }
    single { PartisjonertOppgaveRepository(oppgavetypeRepository = get()) }
    single { K9SakOppgaveTilDVHMapper() }
    single { K9KlageOppgaveTilDVHMapper() }
    single { OppgaveRepository(oppgavetypeRepository = get()) }
    single {
        StatistikkRepository(
            dataSource = get(),
            oppgavetypeRepository = get(),
            aktiveOmråder = Områder.entries.toSet(),
        )
    }

    single { StatistikkPublishere(mockk(), mockk(), mockk(), mockk()) }

    single {
        OppgavestatistikkTjeneste(
            publishere = get(),
            transactionalManager = get(),
            statistikkRepository = get(),
            pepCacheRepository = get(),
            appversjonsvakt = get(),
            eventRepository = get(),
        )
    }


    single {
        FeltdefinisjonTjeneste(
            feltdefinisjonRepository = get(),
            områdeRepository = get(),
            transactionalManager = get()
        )
    }
    single {
        OppgaveV3Tjeneste(
            oppgaveV3Repository = get(),
            oppgavetypeRepository = get(),
            områdeRepository = get(),
        )
    }
    single {
        OppgavetypeTjeneste(
            oppgavetypeRepository = get(),
            områdeRepository = get(),
            feltdefinisjonRepository = get(),
            transactionalManager = get(),
            gyldigeFeltutledere = get()
        )
    }

    single {
        EventRepository(
            dataSource = get(),
            appversjonsvakt = get(),
        )
    }

    single {
        EventTilOppgaveAdapter(
            eventRepository = get<EventRepository>(),
            oppgaveV3Tjeneste = get<OppgaveV3Tjeneste>(),
            transactionalManager = get<TransactionalManager>(),
            eventBeriker = get<EventBeriker>(),
            oppgaveOppdatertHandler = get<OppgaveOppdatertHandler>(),
            ajourholdTjeneste = get<AktivOgPartisjonertOppgaveAjourholdTjeneste>(),
            statistikkRepository = get<StatistikkRepository>(),
            feilRekkefølgeSjekker = get(),
            appversjonsvakt = get(),
        )
    }

    single {
        AktivOgPartisjonertOppgaveAjourholdTjeneste(
            partisjonertOppgaveRepository = get(),
        )
    }


    single {
        HistorikkvaskTjeneste(
            eventRepository = get(),
            oppgaveV3Tjeneste = get(),
            eventTilOppgaveAdapter = get(),
            transactionalManager = get(),
            appversjonsvakt = get(),
        )
    }

    single {
        EventBeriker(
            k9SakBeriker = get(),
            k9KlageBeriker = get(),
        )
    }

    single {
        OppgaveOppdatertHandler(
            oppgaveRepository = get(),
            reservasjonV3Tjeneste = get(),
            pepCacheService = get(),
            køpåvirkendeHendelseChannel = get(named("KøpåvirkendeHendelseChannel")),
        )
    }

    single<K9SakSystemKlientInterfaceKludge> {
        K9SakSystemKlientLocal()
    }

    single<K9KlageBerikerInterfaceKludge> {
        K9KlageBerikerKlientLocal()
    }

    single {
        ReservasjonV3Repository(
            transactionalManager = get(),
        )
    }

    single {
        ReservasjonV3Tjeneste(
            transactionalManager = get(),
            reservasjonV3Repository = get(),
            reservasjonsnøkkelOppgaveOppslag = get(),
            pepClient = get(),
            saksbehandlerRepository = get(),
            køpåvirkendeHendelseChannel = get(named("KøpåvirkendeHendelseChannel")),
        )
    }

    single {
        ReservasjonV3DtoBuilder(
            pdlService = get(),
            saksbehandlerRepository = get()
        )
    }

    single {
        OppgaveKoTjeneste(
            transactionalManager = get(),
            oppgaveKoRepository = get(),
            oppgaveQueryService = get(),
            reservasjonV3Tjeneste = get(),
            saksbehandlerRepository = get(),
            pepClient = get(),
            pdlService = get(),
            køpåvirkendeHendelseChannel = get(named("KøpåvirkendeHendelseChannel")),
            feltdefinisjonTjeneste = get(),
            oppgaveSammendragDtoBuilder = get()
        )
    }

    single {
        OppgaveQueryRepository(
            datasource = get(),
            feltdefinisjonRepository = get()
        )
    }

    single {
        OppgaveQueryService(
            datasource = get(),
            oppgaveQueryRepository = get(),
            oppgaveRepository = get(),
            partisjonertOppgaveRepository = get(),
        )
    }

    single {
        OppgaveKoRepository(
            datasource = get(),
            områdeRepository = get()
        )
    }

    single {
        ReservasjonApisTjeneste(
            saksbehandlerRepository = get(),
            reservasjonV3Tjeneste = get(),
            transactionalManager = get(),
            reservasjonV3DtoBuilder = get(),
            aktivOppgaveOppslag = get(),
            pepClient = get(),
            oppgaveSammendragDtoBuilder = get(),
        )
    }

    single {
        PepCacheRepository(dataSource = get())
    }

    single<AktivOppgaveOppslag> {
        AktivOppgaveOppslagPartisjonert(
            oppgavetypeRepository = get(),
            transactionalManager = get(),
        )
    }
    single<ReservasjonsnøkkelOppgaveOppslag> {
        ReservasjonsnøkkelOppgaveOppslagPartisjonert(
            oppgavetypeRepository = get(),
            transactionalManager = get(),
        )
    }
    single<TemporalOppgaveOppslag> {
        TemporalOppgaveOppslagOppgaveV3(get(), get())
    }

    single<ForvaltningRepository> {
        ForvaltningRepository(
            oppgavetypeRepository = get(),
            transactionalManager = get(),
        )
    }

    single<AvstemmingsTjeneste> {
        AvstemmingsTjeneste(
            oppgaveQueryService = get(),
            k9SakAvstemmingsklient = get(),
            k9KlageAvstemmingsklient = get(),
            k9PunsjAvstemmingsklient = get(),
        )
    }

    single {
        RefreshK9v3Tjeneste(
            k9SakService = get(),
            oppgaveQueryService = get(),
            oppgaveKoRepository = get(),
            transactionalManager = get()
        )
    }

    single {
        K9SøkeboksTjeneste(
            queryService = get(),
            pdlService = get(),
            pepClient = get(),
        )
    }

    single { Oppgavesøkere(K9Oppgavesøk(), AktivitetspengerOppgavesøk(), UngOppgavesøk()) }
    single { OppgaveSammendragDtoBuilder(oppgavesøkere = get(), pdlService = get()) }
    single {
        SøkeboksTjeneste(
            pdlService = get(),
            pepClient = get(),
            oppgaveSammendragDtoBuilder = get(),
            queryService = get(),
            oppgavesøkere = get(),
        )
    }

    single {
        SisteOppgaverRepository(dataSource = get())
    }

    single {
        SisteOppgaverTjeneste(
            sisteOppgaverRepository = get(),
            oppgaveRepository = get(),
            pepClient = get(),
            pdlService = get(),
            transactionalManager = get(),
        )
    }

    single {
        K9StatusService(
            queryService = get(),
        )
    }

    single {
        K9DagensTallService(
            queryService = get(),
        )
    }

    single {
        no.nav.k9.los.nøkkeltall.avdelingsleder.inngangogferdigstilte.K9InngangOgFerdigstilteService(
            kilde = get(),
        )
    }

    single {
        no.nav.k9.los.nøkkeltall.avdelingsleder.inngangogferdigstilte.AktivitetspengerInngangOgFerdigstilteService(
            queryService = get(),
        )
    }

    single {
        no.nav.k9.los.nøkkeltall.avdelingsleder.inngangogferdigstilte.UngInngangOgFerdigstilteService(queryService = get())
    }

    single {
        no.nav.k9.los.nøkkeltall.avdelingsleder.inngangogferdigstilte.InngangOgFerdigstilteService(
            k9 = get(),
            aktivitetspenger = get(),
            ungdomsprogramytelsen = get(),
        )
    }

    single {
        K9FerdigstiltePerEnhetService(
            queryService = get()
        )
    }

    single {
        K9NyeOgFerdigstilteService(
            queryService = get()
        )
    }

    single {
        no.nav.k9.los.nøkkeltall.saksbehandler.nyeogferdigstilte.K9NyeOgFerdigstilteAdapter(kilde = get())
    }

    single {
        no.nav.k9.los.nøkkeltall.saksbehandler.nyeogferdigstilte.AktivitetspengerNyeOgFerdigstilteService(queryService = get())
    }

    single {
        no.nav.k9.los.nøkkeltall.saksbehandler.nyeogferdigstilte.UngNyeOgFerdigstilteService(queryService = get())
    }

    single {
        no.nav.k9.los.nøkkeltall.saksbehandler.nyeogferdigstilte.NyeOgFerdigstilteService(
            k9 = get(),
            aktivitetspenger = get(),
            ungdomsprogramytelsen = get(),
        )
    }

    single {
        K9StatusFordelingService(
            queryService = get()
        )
    }

    single {
        no.nav.k9.los.nøkkeltall.avdelingsleder.statusfordeling.AktivitetspengerStatusFordelingService(
            queryService = get()
        )
    }

    single {
        no.nav.k9.los.nøkkeltall.avdelingsleder.statusfordeling.UngStatusFordelingService(queryService = get())
    }

    single {
        no.nav.k9.los.nøkkeltall.avdelingsleder.statusfordeling.StatusFordelingService(
            k9 = get(),
            aktivitetspenger = get(),
            ungdomsprogramytelsen = get(),
        )
    }

    single<LagretSøkRepository> {
        LagretSøkRepository(dataSource = get())
    }

    single<LagretSøkTjeneste> {
        LagretSøkTjeneste(
            saksbehandlerRepository = get(),
            lagretSøkRepository = get(),
            oppgaveQueryService = get()
        )
    }

    single<UttrekkRepository> {
        UttrekkRepository(dataSource = get())
    }

    single<UttrekkTjeneste> {
        UttrekkTjeneste(
            uttrekkRepository = get(),
            lagretSøkRepository = get(),
            saksbehandlerRepository = get()
        )
    }

    single<UttrekkJobb> {
        UttrekkJobb(
            oppgaveQueryService = get(),
            uttrekkTjeneste = get(),
            saksbehandlerRepository = get(),
        )
    }

    single<UttrekkCsvGenerator> {
        UttrekkCsvGenerator()
    }

    single {
        FeilRekkefølgeSjekker()
    }

    single<ISifAbacPdpKlient>(named("sifAbacPdpKlientK9")) {
        SifAbacPdpKlientLocal()
    }

    single<ISifAbacPdpKlient>(named("sifAbacPdpKlientAktivitetspenger")) {
        SifAbacPdpKlientLocal()
    }

    single<ISifAbacPdpKlient>(named("sifAbacPdpKlientUngdomsprogramytelsen")) {
        SifAbacPdpKlientLocal()
    }

    single {
        SifAbacPdpKlient(
            sifAbacPdpKlientK9 = get<ISifAbacPdpKlient>(named("sifAbacPdpKlientK9")),
            sifAbacPdpKlientAktivitetspenger = get<ISifAbacPdpKlient>(named("sifAbacPdpKlientAktivitetspenger")),
            sifAbacPdpKlientUngdomsprogramytelsen = get<ISifAbacPdpKlient>(named("sifAbacPdpKlientUngdomsprogramytelsen"))
        )
    }
}
