package tn.tukhnanutha.parc.mqtt;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.TrustManagerFactory;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.security.cert.CertificateFactory;

/** Fabrique de connexions TLS qui ne fait confiance qu'à l'autorité de certification du projet (fichier PEM). */
final class FabriqueTls {
    private FabriqueTls() {}

    static SSLSocketFactory depuis(String fichierCa) {
        try (InputStream in = Files.newInputStream(Path.of(fichierCa))) {
            KeyStore magasin = KeyStore.getInstance(KeyStore.getDefaultType());
            magasin.load(null, null);
            int i = 0;
            for (var certificat : CertificateFactory.getInstance("X.509").generateCertificates(in)) {
                magasin.setCertificateEntry("ca-" + i++, certificat);
            }
            TrustManagerFactory confiance = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
            confiance.init(magasin);
            SSLContext contexte = SSLContext.getInstance("TLSv1.2");
            contexte.init(null, confiance.getTrustManagers(), null);
            return contexte.getSocketFactory();
        } catch (Exception e) {
            throw new IllegalStateException("Autorité de certification MQTT illisible : " + fichierCa);
        }
    }
}
