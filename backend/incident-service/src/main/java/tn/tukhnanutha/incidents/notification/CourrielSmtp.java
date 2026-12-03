package tn.tukhnanutha.incidents.notification;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;
import tn.tukhnanutha.incidents.IncidentsProperties;

/** Envoie les e-mails par SMTP (spring.mail.* : MAIL_HOST, MAIL_PORT, MAIL_UTILISATEUR, MAIL_MOT_DE_PASSE). */
@Component
@ConditionalOnProperty(prefix = "incidents.courriel", name = "actif", havingValue = "true", matchIfMissing = true)
public class CourrielSmtp implements EnvoiCourriel {

    private final JavaMailSender smtp;
    private final IncidentsProperties proprietes;

    public CourrielSmtp(JavaMailSender smtp, IncidentsProperties proprietes) {
        this.smtp = smtp;
        this.proprietes = proprietes;
    }

    @Override
    public void envoyer(String adresse, String sujet, String corps) {
        try {
            MimeMessage message = smtp.createMimeMessage();
            MimeMessageHelper aide = new MimeMessageHelper(message, false, "UTF-8");
            aide.setFrom(proprietes.courriel().expediteur());
            aide.setTo(adresse);
            aide.setSubject(sujet);
            aide.setText(corps, false);
            smtp.send(message);
        } catch (MessagingException e) {
            throw new MailSendException("Message invalide", e);
        }
    }
}
