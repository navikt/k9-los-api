package no.nav.k9.los.lagretsok

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isNotEqualTo
import no.nav.k9.los.kodeverk.PersonBeskyttelseType
import no.nav.k9.los.oppgavedefinisjon.Oppgavestatus
import no.nav.k9.los.oppgavedefinisjon.omraade.Områder
import no.nav.k9.los.oppgaveuthenting.query.dto.query.FeltverdiOppgavefilter
import no.nav.k9.los.oppgaveuthenting.query.dto.query.OppgaveQuery
import no.nav.k9.los.oppgaveuthenting.query.mapping.EksternFeltverdiOperator
import no.nav.k9.los.saksbehandleradmin.Saksbehandler
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.time.LocalDateTime

class LagretSøkTest {

    private val saksbehandler = Saksbehandler(
        id = 123L,
        navident = "test",
        navn = "Test Testersen",
        epost = "test@nav.no",
        enhet = null,
        områder = listOf(Områder.K9),
        skjermet = false,
    )

    private val annenSaksbehandler = Saksbehandler(
        id = 456L,
        navident = "annen",
        navn = "Annen Testersen",
        epost = "annen@nav.no",
        enhet = null,
        områder = listOf(Områder.K9),
        skjermet = false,
    )

    @Test
    fun `standard lagret søk for UNG har åpne og ventende oppgaver med riktig personbeskyttelse`() {
        val statusfilter = FeltverdiOppgavefilter(
            område = null,
            kode = "oppgavestatus",
            operator = EksternFeltverdiOperator.IN,
            verdi = listOf(Oppgavestatus.AAPEN.kode, Oppgavestatus.VENTER.kode)
        )

        val standardSøk = LagretSøk.defaultQuery(Områder.UNGDOMSPROGRAMYTELSEN, kode6 = false)

        assertThat(standardSøk.filtere).isEqualTo(
            listOf(
                statusfilter,
                FeltverdiOppgavefilter(
                    område = null,
                    kode = "personbeskyttelse",
                    operator = EksternFeltverdiOperator.NOT_IN,
                    verdi = listOf(PersonBeskyttelseType.KODE7.kode, PersonBeskyttelseType.EGEN_ANSATT.kode)
                )
            )
        )
        assertThat(standardSøk.order).isEqualTo(emptyList())

        val kode6Søk = LagretSøk.defaultQuery(Områder.UNGDOMSPROGRAMYTELSEN, kode6 = true)
        assertThat(kode6Søk.filtere).isEqualTo(
            listOf(
                statusfilter,
                FeltverdiOppgavefilter(
                    område = null,
                    kode = "personbeskyttelse",
                    operator = EksternFeltverdiOperator.IN,
                    verdi = listOf(PersonBeskyttelseType.KODE6.kode)
                )
            )
        )
    }

    @Test
    fun `opprettSøk skal opprette nytt søk med riktige verdier`() {
        val opprettLagretSøk = NyttLagretSøkRequest(
            tittel = "Test søk",
            query = LagretSøk.defaultQuery(Områder.K9, false)
        )

        val lagretSøk = LagretSøk.nyttSøk(Områder.K9, saksbehandler, opprettLagretSøk)

        assertThat(lagretSøk.id).isEqualTo(null)
        assertThat(lagretSøk.lagetAv).isEqualTo(123L)
        assertThat(lagretSøk.versjon).isEqualTo(1)
        assertThat(lagretSøk.tittel).isEqualTo("Test søk")
        assertThat(lagretSøk.beskrivelse).isEqualTo("")
    }

    @Test
    fun `endre skal oppdatere søk med nye verdier og inkrementere versjon`() {
        val opprettLagretSøk = NyttLagretSøkRequest(
            tittel = "Opprinnelig tittel",
            query = LagretSøk.defaultQuery(Områder.K9, false)
        )

        val lagretSøk = LagretSøk.nyttSøk(Områder.K9, saksbehandler, opprettLagretSøk)
        val nyQuery = OppgaveQuery()

        val endreLagretSøk = EndreLagretSøkRequest(
            id = 1L,
            tittel = "Ny tittel",
            beskrivelse = "Ny beskrivelse",
            versjon = lagretSøk.versjon,
            query = nyQuery
        )

        lagretSøk.endre(endreLagretSøk, saksbehandler)

        assertThat(lagretSøk.versjon).isEqualTo(2)
        assertThat(lagretSøk.tittel).isEqualTo("Ny tittel")
        assertThat(lagretSøk.beskrivelse).isEqualTo("Ny beskrivelse")
        assertThat(lagretSøk.query).isEqualTo(nyQuery)
    }

    @Test
    fun `endre skal kaste exception hvis annen saksbehandler prøver å endre`() {
        val opprettLagretSøk = NyttLagretSøkRequest(
            tittel = "Test søk",
            query = LagretSøk.defaultQuery(Områder.K9, false)
        )

        val lagretSøk = LagretSøk.nyttSøk(Områder.K9, saksbehandler, opprettLagretSøk)

        val endreLagretSøk = EndreLagretSøkRequest(
            id = 1L,
            tittel = "Ny tittel",
            beskrivelse = "Ny beskrivelse",
            query = OppgaveQuery(),
            versjon = lagretSøk.versjon
        )

        val exception = assertThrows<IllegalStateException> {
            lagretSøk.endre(endreLagretSøk, annenSaksbehandler)
        }

        assertThat(exception.message).isEqualTo("Kan ikke endre lagret søk som ikke er opprettet av seg selv")
    }

    @Test
    fun `sjekkOmKanSlette skal ikke kaste exception for eier`() {
        val opprettLagretSøk = NyttLagretSøkRequest(
            tittel = "Test søk",
            query = LagretSøk.defaultQuery(Områder.K9, false)
        )

        val lagretSøk = LagretSøk.nyttSøk(Områder.K9, saksbehandler, opprettLagretSøk)

        // Skal ikke kaste exception
        lagretSøk.sjekkOmKanSlette(saksbehandler)
    }

    @Test
    fun `sjekkOmKanSlette skal kaste exception hvis annen saksbehandler prøver å slette`() {
        val opprettLagretSøk = NyttLagretSøkRequest(
            tittel = "Test søk",
            query = LagretSøk.defaultQuery(Områder.K9, false)
        )

        val lagretSøk = LagretSøk.nyttSøk(Områder.K9, saksbehandler, opprettLagretSøk)

        val exception = assertThrows<IllegalStateException> {
            lagretSøk.sjekkOmKanSlette(annenSaksbehandler)
        }

        assertThat(exception.message).isEqualTo("Kan ikke slette lagret søk som ikke er opprettet av seg selv")
    }

    @Test
    fun `equals skal være false mot null`() {
        val lagretSøk = LagretSøk.nyttSøk(Områder.K9, saksbehandler, NyttLagretSøkRequest("Test", LagretSøk.defaultQuery(Områder.K9, false)))

        assertThat(lagretSøk.equals(null)).isFalse()
    }

    @Test
    fun `equals skal være true for objekter med samme id når begge har id`() {
        val lagretSøk1 = LagretSøk.fraEksisterende(1L, 123L, Områder.K9, 1L, "Tittel1", "Beskrivelse1", LocalDateTime.now())
        val lagretSøk2 = LagretSøk.fraEksisterende(1L, 123L, Områder.K9, 2L, "Tittel2", "Beskrivelse2", LocalDateTime.now())

        assertThat(lagretSøk1).isEqualTo(lagretSøk2)
    }

    @Test
    fun `equals skal være false for objekter med forskjellig id`() {
        val lagretSøk1 = LagretSøk.fraEksisterende(1L, 123L, Områder.K9, 1L, "Tittel", "Beskrivelse", LocalDateTime.now())
        val lagretSøk2 = LagretSøk.fraEksisterende(2L, 123L, Områder.K9, 1L, "Tittel", "Beskrivelse", LocalDateTime.now())

        assertThat(lagretSøk1).isNotEqualTo(lagretSøk2)
    }

    @Test
    fun `equals skal være false når ett objekt har id og det andre ikke`() {
        val lagretSøkUtenId = LagretSøk.nyttSøk(Områder.K9, saksbehandler, NyttLagretSøkRequest("Test", LagretSøk.defaultQuery(Områder.K9, false)))
        val lagretSøkMedId = LagretSøk.fraEksisterende(1L, 123L, Områder.K9, 1L, "Test", "Beskrivelse", LocalDateTime.now())

        assertThat(lagretSøkUtenId).isNotEqualTo(lagretSøkMedId)
        assertThat(lagretSøkMedId).isNotEqualTo(lagretSøkUtenId)
    }

    @Test
    fun `equals skal bruke object identity for objekter uten id`() {
        val lagretSøk1 = LagretSøk.nyttSøk(Områder.K9, saksbehandler, NyttLagretSøkRequest("Test", LagretSøk.defaultQuery(Områder.K9, false)))
        val lagretSøk2 = LagretSøk.nyttSøk(Områder.K9, saksbehandler, NyttLagretSøkRequest("Test", LagretSøk.defaultQuery(Områder.K9, false)))

        // To forskjellige objekter uten id skal ikke være like
        assertThat(lagretSøk1).isNotEqualTo(lagretSøk2)
    }

    @Test
    fun `hashCode skal være konsistent med equals for objekter med id`() {
        val lagretSøk1 = LagretSøk.fraEksisterende(1L, 123L, Områder.K9, 1L, "Tittel1", "Beskrivelse1", LocalDateTime.now())
        val lagretSøk2 = LagretSøk.fraEksisterende(1L, 123L, Områder.K9, 2L, "Tittel2", "Beskrivelse2", LocalDateTime.now())

        assertThat(lagretSøk1.hashCode()).isEqualTo(lagretSøk2.hashCode())
    }

    @Test
    fun `hashCode skal være forskjellig for objekter med forskjellig id`() {
        val lagretSøk1 = LagretSøk.fraEksisterende(1L, 123L, Områder.K9, 1L, "Tittel", "Beskrivelse", LocalDateTime.now())
        val lagretSøk2 = LagretSøk.fraEksisterende(2L, 123L, Områder.K9, 1L, "Tittel", "Beskrivelse", LocalDateTime.now())

        assertThat(lagretSøk1.hashCode()).isNotEqualTo(lagretSøk2.hashCode())
    }

    @Test
    fun `hashCode skal bruke object identity for objekter uten id`() {
        val lagretSøk1 = LagretSøk.nyttSøk(Områder.K9, saksbehandler, NyttLagretSøkRequest("Test", LagretSøk.defaultQuery(Områder.K9, false)))
        val lagretSøk2 = LagretSøk.nyttSøk(Områder.K9, saksbehandler, NyttLagretSøkRequest("Test", LagretSøk.defaultQuery(Områder.K9, false)))

        // To forskjellige objekter uten id skal ha forskjellig hashCode
        assertThat(lagretSøk1.hashCode()).isNotEqualTo(lagretSøk2.hashCode())
    }
}
