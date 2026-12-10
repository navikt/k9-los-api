package no.nav.k9.los.domeneadaptere.avstemming.k9.saksbehandling.systemklient

import no.nav.k9.los.domeneadaptere.avstemming.k9.saksbehandling.Behandlingstilstand
import no.nav.k9.los.infrastruktur.idtoken.IIdToken

class LocalSakAvstemmingsklient : SakAvstemmingsklient {
    override fun hentÅpneBehandlinger(idToken: IIdToken): List<Behandlingstilstand> {
        return emptyList()
    }
}