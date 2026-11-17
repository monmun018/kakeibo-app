package kakeibo.platform.mail;

import jakarta.mail.Authenticator;
import jakarta.mail.Message;
import jakarta.mail.MessagingException;
import jakarta.mail.PasswordAuthentication;
import jakarta.mail.Session;
import jakarta.mail.Transport;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import java.nio.charset.StandardCharsets;
import java.util.Properties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** SMTP implementation of {@link TransactionalEmailSender} backed by Jakarta Mail (Angus Mail). */
@Component
public class SmtpTransactionalEmailSender implements TransactionalEmailSender {

    private static final Logger log = LoggerFactory.getLogger(SmtpTransactionalEmailSender.class);

    private final boolean enabled;
    private final String host;
    private final int port;
    private final String username;
    private final String password;
    private final String fromAddress;
    private final boolean starttls;
    private final boolean auth;

    /** Creates the SMTP sender from configured {@code app.security.mail.*} properties. */
    public SmtpTransactionalEmailSender(
            @Value("${app.security.mail.enabled:false}") boolean enabled,
            @Value("${app.security.mail.host:}") String host,
            @Value("${app.security.mail.port:587}") int port,
            @Value("${app.security.mail.username:}") String username,
            @Value("${app.security.mail.password:}") String password,
            @Value("${app.security.mail.from:no-reply@kakeibo.local}") String fromAddress,
            @Value("${app.security.mail.starttls:true}") boolean starttls,
            @Value("${app.security.mail.auth:true}") boolean auth) {
        this.enabled = enabled;
        this.host = host == null ? "" : host.trim();
        this.port = port;
        this.username = username == null ? "" : username.trim();
        this.password = password == null ? "" : password;
        this.fromAddress = fromAddress == null ? "no-reply@kakeibo.local" : fromAddress.trim();
        this.starttls = starttls;
        this.auth = auth;
    }

    @Override
    public void send(String recipientEmail, String subject, String body) {
        if (!enabled || host.isBlank()) {
            throw new EmailDeliveryUnavailableException("Transactional email delivery is not configured");
        }
        if (auth && (username.isBlank() || password.isBlank())) {
            throw new EmailDeliveryUnavailableException("SMTP credentials are not configured");
        }
        Properties props = new Properties();
        props.put("mail.smtp.host", host);
        props.put("mail.smtp.port", Integer.toString(port));
        props.put("mail.smtp.auth", Boolean.toString(auth));
        props.put("mail.smtp.starttls.enable", Boolean.toString(starttls));
        props.put("mail.smtp.starttls.required", Boolean.toString(starttls));
        props.put("mail.smtp.connectiontimeout", "5000");
        props.put("mail.smtp.timeout", "5000");
        props.put("mail.smtp.writetimeout", "5000");

        Session session =
                auth
                        ? Session.getInstance(
                                props,
                                new Authenticator() {
                                    @Override
                                    protected PasswordAuthentication getPasswordAuthentication() {
                                        return new PasswordAuthentication(username, password);
                                    }
                                })
                        : Session.getInstance(props);

        try {
            MimeMessage message = new MimeMessage(session);
            message.setFrom(new InternetAddress(fromAddress));
            message.setRecipients(Message.RecipientType.TO, InternetAddress.parse(recipientEmail, false));
            message.setSubject(subject, StandardCharsets.UTF_8.name());
            message.setText(body, StandardCharsets.UTF_8.name());
            Transport.send(message);
        } catch (MessagingException ex) {
            log.warn("Transactional email delivery failed host={} port={} errorType={}", host, port, ex.getClass().getSimpleName());
            throw new EmailDeliveryUnavailableException("Failed to send transactional email", ex);
        }
    }
}
