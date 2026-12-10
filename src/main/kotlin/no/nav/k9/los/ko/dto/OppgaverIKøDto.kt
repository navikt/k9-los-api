package no.nav.k9.los.ko.dto

import no.nav.k9.los.oppgaveuthenting.sammendrag.KodeOgNavnDto
import no.nav.k9.los.oppgaveuthenting.sammendrag.OppgaveSammendragDto

data class OppgaverIKøDto(
    val sorteringskolonne: KodeOgNavnDto?,
    val oppgaver: List<OppgaveIKøDto>,
)

data class OppgaveIKøDto(
    val oppgave: OppgaveSammendragDto,
    val sorteringsverdi: String?,
)
