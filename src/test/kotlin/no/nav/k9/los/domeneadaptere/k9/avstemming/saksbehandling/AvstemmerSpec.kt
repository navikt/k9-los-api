package no.nav.k9.los.domeneadaptere.k9.avstemming.saksbehandling

import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import no.nav.k9.los.domeneadaptere.avstemming.k9.AvstemmingsTjeneste
import no.nav.k9.los.domeneadaptere.avstemming.k9.Avstemmingsrapport
import no.nav.k9.los.domeneadaptere.avstemming.k9.punsj.Journalposttilstand
import no.nav.k9.los.domeneadaptere.avstemming.k9.punsj.systemklient.PunsjAvstemmingsklient
import no.nav.k9.los.domeneadaptere.avstemming.k9.saksbehandling.Behandlingstilstand
import no.nav.k9.los.domeneadaptere.avstemming.k9.saksbehandling.SakAvstemmer
import no.nav.k9.los.kodeverk.BehandlingStatus
import no.nav.k9.los.domeneadaptere.eventtiloppgave.k9.kodeverk.K9FagsakYtelseType
import no.nav.k9.los.domeneadaptere.eventlager.Fagsystem
import no.nav.k9.los.infrastruktur.abac.cache.PepCacheRepository
import no.nav.k9.los.oppgavedefinisjon.omraade.Område
import no.nav.k9.los.oppgavedefinisjon.Oppgavestatus
import no.nav.k9.los.oppgavedefinisjon.omraade.Områder
import no.nav.k9.los.oppgavedefinisjon.oppgavetype.Oppgavetype
import no.nav.k9.los.oppgaveuthenting.Oppgave
import no.nav.k9.los.oppgaveuthenting.Oppgavefelt
import no.nav.k9.los.oppgaveuthenting.query.OppgaveQueryService
import no.nav.k9.los.oppgaveuthenting.query.QueryTilgang
import java.time.LocalDateTime
import java.util.*


class AvstemmerSpec : FreeSpec({
    "Punsj-avstemming filtrerer også journalposter fra kildesystemet" {
        val ordinær = Journalposttilstand("1", "ordinær", null)
        val kode6 = Journalposttilstand("2", "kode6", null)
        val ukjent = Journalposttilstand("3", "ukjent", null)
        val klient = mockk<PunsjAvstemmingsklient>()
        every { klient.hentUferdigeJournalposter() } returns listOf(ordinær, kode6, ukjent)
        val cache = mockk<PepCacheRepository>()
        every { cache.hentKode6Status(Områder.K9, setOf("ordinær", "kode6", "ukjent")) } returns
            mapOf("ordinær" to false, "kode6" to true)
        val queryService = mockk<OppgaveQueryService>()
        every { queryService.queryForOppgave(match { it.tilgang == QueryTilgang.UTEN_KODE6 }) } returns emptyList()
        every { queryService.queryForOppgave(match { it.tilgang == QueryTilgang.KUN_KODE6 }) } returns emptyList()
        val tjeneste = AvstemmingsTjeneste(queryService, mockk(), mockk(), klient, cache, mockk())

        val ordinærRapport = tjeneste.avstem(Fagsystem.PUNSJ, idToken = mockk(), kode6 = false) as Avstemmingsrapport.JournalpostRapport
        val kode6Rapport = tjeneste.avstem(Fagsystem.PUNSJ, idToken = mockk(), kode6 = true) as Avstemmingsrapport.JournalpostRapport

        ordinærRapport.forekomsterIFagsystemSomManglerILos shouldBe listOf(ordinær)
        kode6Rapport.forekomsterIFagsystemSomManglerILos shouldBe listOf(kode6)
    }

    "Åpen behandling" - {
        val behandlingUuid = UUID.randomUUID().toString()
        val behandlinger = listOf(Testdata.testBehandlingstilstand(behandlingUuid))
        "og korresponderende åpen oppgave" - {
            val oppgaver = listOf(Testdata.testOppgave(behandlingUuid))
            "skal gi ingen diff" {
                val rapport = SakAvstemmer.regnUtDiff(Fagsystem.K9SAK, behandlinger, oppgaver)
                rapport.forekomsterILosSomManglerIFagsystem shouldBe emptyList()
                rapport.forekomsterIFagsystemSomManglerILos shouldBe emptyList()
            }
        }
    }
    "Avsluttet behandling" - {
        val behandlingUuid = UUID.randomUUID().toString()
        val behandlinger = listOf(Testdata.testBehandlingstilstand(behandlingUuid, behandlingStatus = BehandlingStatus.AVSLUTTET))
        "og korresponderende oppgave med annen status" - {
            val oppgaver = listOf(Testdata.testOppgave(behandlingUuid, status = Oppgavestatus.AAPEN))
            "skal gi diff på ulikt innhold i oppgaven" {
                val rapport = SakAvstemmer.regnUtDiff(Fagsystem.K9SAK, behandlinger, oppgaver)
                rapport.forekomsterILosSomManglerIFagsystem shouldBe emptyList()
                rapport.forekomsterIFagsystemSomManglerILos shouldBe emptyList()
                rapport.forekomsterMedUliktInnhold.size shouldBe 1
            }
        }
    }

    "Behandling under utredning" - {
        val behandlingUuid = UUID.randomUUID().toString()
        val behandlingstatus = BehandlingStatus.UTREDES
        val behandlinger = listOf(Testdata.testBehandlingstilstand(behandlingUuid, behandlingStatus = behandlingstatus))
        "og autopunkt" - { //autopunkt == true når ventefrist er satt
            "og korresponderende oppgave på vent" - {
                val oppgaver = listOf(Testdata.testOppgave(behandlingUuid, status = Oppgavestatus.VENTER))
                "skal gi ingen diff" {
                    val rapport = SakAvstemmer.regnUtDiff(Fagsystem.K9SAK, behandlinger, oppgaver)
                    rapport.forekomsterILosSomManglerIFagsystem shouldBe emptyList()
                    rapport.forekomsterIFagsystemSomManglerILos shouldBe emptyList()
                    rapport.forekomsterMedUliktInnhold  shouldBe emptyList()
                    rapport.forekomsterSomGranskesManuelt shouldBe emptyList()
                }
            }
            "og korresponderende oppgave annen status enn på vent" - {
                val oppgaver = listOf(Testdata.testOppgave(behandlingUuid, status = Oppgavestatus.AAPEN))
                "skal gi diff på ulikt innhold i oppgaven" {
                    val rapport = SakAvstemmer.regnUtDiff(Fagsystem.K9SAK, behandlinger, oppgaver)
                    rapport.forekomsterMedUliktInnhold.size shouldBe 1
                }
            }
        }
        "og manuelt aksjonspunkt" - { //manuelt aksjonspunkt == false når ventefrist ikke er satt
            val behandlingerUtenVenteFrist = listOf(
                Testdata.testBehandlingstilstand(
                    behandlingUuid,
                    behandlingStatus = behandlingstatus,
                    harManueltAP = true,
                    venteFrist = null
                )
            )
            "og korresponderende åpen oppgave" - {
                val oppgaver = listOf(Testdata.testOppgave(behandlingUuid, status = Oppgavestatus.AAPEN))
                "skal gi ingen diff" {
                    val rapport = SakAvstemmer.regnUtDiff(Fagsystem.K9SAK, behandlingerUtenVenteFrist, oppgaver)
                    rapport.forekomsterILosSomManglerIFagsystem shouldBe emptyList()
                    rapport.forekomsterIFagsystemSomManglerILos shouldBe emptyList()
                    rapport.forekomsterMedUliktInnhold  shouldBe emptyList()
                    rapport.forekomsterSomGranskesManuelt shouldBe emptyList()
                }
            }
            "og korresponderende oppgave med annen status" - {
                val oppgaver = listOf(Testdata.testOppgave(behandlingUuid, status = Oppgavestatus.VENTER))
                "skal gi diff på ulikt innhold i oppgaven" {
                    val rapport = SakAvstemmer.regnUtDiff(Fagsystem.K9SAK, behandlingerUtenVenteFrist, oppgaver)
                    rapport.forekomsterILosSomManglerIFagsystem shouldBe emptyList()
                    rapport.forekomsterIFagsystemSomManglerILos shouldBe emptyList()
                    rapport.forekomsterMedUliktInnhold.size shouldBe 1
                }
            }
        }
    }
})

object Testdata {
    fun testBehandlingstilstand(
        behandlingUuid: String = UUID.randomUUID().toString(),
        saksnummer: String = System.nanoTime().toString() + "",
        behandlingStatus: BehandlingStatus = BehandlingStatus.UTREDES,
        ytelseType: K9FagsakYtelseType = K9FagsakYtelseType.PLEIEPENGER_SYKT_BARN,
        venteFrist: LocalDateTime? = LocalDateTime.now().plusDays(2),
        harManueltAP: Boolean = true,
        ): Behandlingstilstand {
        return Behandlingstilstand(
            saksnummer,
            behandlingUuid,
            behandlingStatus,
            ytelseType,
            venteFrist,
            harManueltAP
        )
    }

    fun testOppgave(
        eksternId: String = UUID.randomUUID().toString(),
        status: Oppgavestatus = Oppgavestatus.AAPEN,
    ): Oppgave {
        return Oppgave(
            eksternId = eksternId,
            eksternVersjon = "versjon",
            reservasjonsnøkkel = "reservasjonsnøkkel",
            oppgavetype = Oppgavetype(
                eksternId = "123",
                område = Område(eksternId = "test"),
                oppgavebehandlingsUrlTemplate = "\${baseUrl}/fagsak/\${K9.saksnummer}/behandling/\${K9.behandlingUuid}?fakta=default&punkt=default",
                oppgavefelter = setOf()
            ),
            status = status,
            endretTidspunkt = LocalDateTime.now(),
            felter = listOf(
                Oppgavefelt(
                    område = Områder.K9,
                    eksternId = "saksnummer",
                    verdi = "saksnummer123",
                    listetype = false,
                    påkrevd = true,
                    verdiBigInt = null,
                ),
                Oppgavefelt(
                    område = Områder.K9,
                    eksternId = "ytelsestype",
                    verdi = "ytelse",
                    listetype = false,
                    påkrevd = true,
                    verdiBigInt = null,
                )
            ),
        )
    }
}
