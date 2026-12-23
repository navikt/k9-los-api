package no.nav.k9.los.infrastruktur.abac.cache

data class PepCacheLukkedeOppgaverDryRun(
    /** Antall oppgaver bestillingen vil forsøke å oppdatere, begrenset av maksAntall. */
    val antall: Long,
)
