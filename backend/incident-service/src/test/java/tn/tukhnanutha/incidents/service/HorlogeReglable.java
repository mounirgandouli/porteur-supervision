package tn.tukhnanutha.incidents.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

/** Horloge de test que l'on peut avancer à la main. */
public class HorlogeReglable extends Clock {

    private Instant maintenant;

    public HorlogeReglable(Instant depart) {
        this.maintenant = depart;
    }

    public void regler(Instant instant) {
        maintenant = instant;
    }

    public void avancer(Duration duree) {
        maintenant = maintenant.plus(duree);
    }

    @Override
    public ZoneId getZone() {
        return ZoneOffset.UTC;
    }

    @Override
    public Clock withZone(ZoneId zone) {
        return this;
    }

    @Override
    public Instant instant() {
        return maintenant;
    }
}
