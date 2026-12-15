package no.nav.k9.los.infrastruktur.abac.tilganger

import com.fasterxml.jackson.module.kotlin.readValue
import io.kotest.matchers.shouldBe
import no.nav.k9.los.infrastruktur.utils.LosObjectMapper
import no.nav.sif.abac.kontrakt.abac.AbacFagsakYtelseType
import org.junit.jupiter.api.Test
import java.time.LocalDateTime

internal class InnloggetAnsattUngV2DtoTest {
    private val utenRettigheter = InnloggetAnsattUngV2Dto(
        brukernavn = "Z123456",
        navn = "Testbruker",
        kanVeiledeUngdomsprogramytelse = false,
        kanVeiledeAktivitetspenger = false,
        kanDrifte = false,
        erUngdomsprogramveileder = false,
        kanBehandleKode6 = false,
        kanBehandleKode7 = false,
        kanBehandleKodeEgenAnsatt = false,
        funksjonellTid = null,
        skalViseDetaljerteFeilmeldinger = false,
        ungdomsprogramytelseSaksbehandlerTilgang = SaksbehandlerTilgangDto(false),
        aktivitetspengerDel1SaksbehandlerTilgang = SaksbehandlerTilgangDto(false),
        aktivitetspengerDel2SaksbehandlerTilgang = SaksbehandlerTilgangDto(false),
        aktuelleYtelser = emptySet(),
        kanOppgavestyreAktivitetspenger = false,
        kanOppgavestyreUngdomsprogram = false
    )
    private val ingenTilganger = Tilganger(
        basis = false,
        kode6 = false,
        oppgavestyring = false,
        reservering = false,
        drift = false
    )

    @Test
    fun `leser alle feltene med avsenders JSON-navn`() {
        val dto = LosObjectMapper.instance.readValue<InnloggetAnsattUngV2Dto>(
            """
            {
                "brukernavn": "Z123456",
                "navn": "Testbruker",
                "kanVeiledeUngdomsprogramytelse": true,
                "kanVeiledeAktivitetspenger": true,
                "kanDrifte": true,
                "erUngdomsprogramveileder": true,
                "kanBehandleKode6": true,
                "kanBehandleKode7": true,
                "kanBehandleKodeEgenAnsatt": true,
                "funksjonellTid": "2026-11-30T14:00:00",
                "skalViseDetaljerteFeilmeldinger": true,
                "ungdomsprogramytelseSaksbehandlerTilgang": {"kanSaksbehandle": true},
                "aktivitetspengerDel1SaksbehandlerTilgang": {"kanSaksbehandle": true},
                "aktivitetspengerDel2SaksbehandlerTilgang": {"kanSaksbehandle": true},
                "aktuelleYtelser": ["AKTIVITETSPENGER", "UNGDOMSYTELSE"],
                "kanOppgavestyreAktivitetspenger": true,
                "kanOppgavestyreUngdomsprogram": true
            }
            """.trimIndent()
        )

        dto shouldBe utenRettigheter.copy(
            kanVeiledeUngdomsprogramytelse = true,
            kanVeiledeAktivitetspenger = true,
            kanDrifte = true,
            erUngdomsprogramveileder = true,
            kanBehandleKode6 = true,
            kanBehandleKode7 = true,
            kanBehandleKodeEgenAnsatt = true,
            funksjonellTid = LocalDateTime.of(2026, 11, 30, 14, 0),
            skalViseDetaljerteFeilmeldinger = true,
            ungdomsprogramytelseSaksbehandlerTilgang = SaksbehandlerTilgangDto(true),
            aktivitetspengerDel1SaksbehandlerTilgang = SaksbehandlerTilgangDto(true),
            aktivitetspengerDel2SaksbehandlerTilgang = SaksbehandlerTilgangDto(true),
            aktuelleYtelser = setOf(AbacFagsakYtelseType.AKTIVITETSPENGER, AbacFagsakYtelseType.UNGDOMSYTELSE),
            kanOppgavestyreAktivitetspenger = true,
            kanOppgavestyreUngdomsprogram = true,
        )
    }

    @Test
    fun `gir ingen tilganger uten rettigheter`() {
        utenRettigheter.tilAktivitetspengerTilganger() shouldBe ingenTilganger
        utenRettigheter.tilUngdomsprogramytelseTilganger() shouldBe ingenTilganger
        LosObjectMapper.instance.readValue<InnloggetAnsattUngV2Dto>(
            LosObjectMapper.instance.writeValueAsString(utenRettigheter)
        ) shouldBe utenRettigheter
    }

    @Test
    fun `veiledning gjelder bare egen ytelse og gir ikke reservering`() {
        val avpVeileder = utenRettigheter.copy(kanVeiledeAktivitetspenger = true)
        avpVeileder.tilAktivitetspengerTilganger() shouldBe ingenTilganger.copy(basis = true)
        avpVeileder.tilUngdomsprogramytelseTilganger() shouldBe ingenTilganger

        val ungVeileder = utenRettigheter.copy(kanVeiledeUngdomsprogramytelse = true)
        ungVeileder.tilUngdomsprogramytelseTilganger() shouldBe ingenTilganger.copy(basis = true)
        ungVeileder.tilAktivitetspengerTilganger() shouldBe ingenTilganger
    }

    @Test
    fun `begge aktivitetspengerdeler gir basis og reservering bare for aktivitetspenger`() {
        listOf(
            utenRettigheter.copy(aktivitetspengerDel1SaksbehandlerTilgang = SaksbehandlerTilgangDto(true)),
            utenRettigheter.copy(aktivitetspengerDel2SaksbehandlerTilgang = SaksbehandlerTilgangDto(true)),
        ).forEach {
            it.tilAktivitetspengerTilganger() shouldBe ingenTilganger.copy(basis = true, reservering = true)
            it.tilUngdomsprogramytelseTilganger() shouldBe ingenTilganger
        }
    }

    @Test
    fun `ung saksbehandler får basis og reservering bare for ungdomsprogramytelsen`() {
        val dto = utenRettigheter.copy(ungdomsprogramytelseSaksbehandlerTilgang = SaksbehandlerTilgangDto(true))
        dto.tilUngdomsprogramytelseTilganger() shouldBe ingenTilganger.copy(basis = true, reservering = true)
        dto.tilAktivitetspengerTilganger() shouldBe ingenTilganger
    }

    @Test
    fun `kode6 og drift gjelder begge ytelser uavhengig av hverandre`() {
        val kode6 = utenRettigheter.copy(kanBehandleKode6 = true)
        kode6.tilAktivitetspengerTilganger() shouldBe ingenTilganger.copy(kode6 = true)
        kode6.tilUngdomsprogramytelseTilganger() shouldBe ingenTilganger.copy(kode6 = true)

        val drift = utenRettigheter.copy(kanDrifte = true)
        drift.tilAktivitetspengerTilganger() shouldBe ingenTilganger.copy(drift = true)
        drift.tilUngdomsprogramytelseTilganger() shouldBe ingenTilganger.copy(drift = true)
    }

    @Test
    fun `oppgavestyring gjelder bare aktivitetspenger`() {
        val dto = utenRettigheter.copy(kanOppgavestyreAktivitetspenger = true)
        dto.tilAktivitetspengerTilganger() shouldBe ingenTilganger.copy(oppgavestyring = true)
        dto.tilUngdomsprogramytelseTilganger() shouldBe ingenTilganger
    }

    @Test
    fun `andre felt gir ikke LOS-tilganger`() {
        val dto = utenRettigheter.copy(
            erUngdomsprogramveileder = true,
            kanBehandleKode7 = true,
            kanBehandleKodeEgenAnsatt = true,
            skalViseDetaljerteFeilmeldinger = true,
            aktuelleYtelser = setOf(AbacFagsakYtelseType.AKTIVITETSPENGER, AbacFagsakYtelseType.UNGDOMSYTELSE),
        )
        dto.tilAktivitetspengerTilganger() shouldBe ingenTilganger
        dto.tilUngdomsprogramytelseTilganger() shouldBe ingenTilganger
    }
}
