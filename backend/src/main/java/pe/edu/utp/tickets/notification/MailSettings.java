package pe.edu.utp.tickets.notification;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * {@code app.mail.*}: what the application does with e-mail. The SMTP connection itself
 * (host, port, user, password) is Spring's {@code spring.mail.*}.
 *
 * @param enabled     false stores notifications as OMITIDO without contacting any server
 * @param from        sender shown to recipients; Gmail requires the authenticated account
 * @param redirectTo  when set, every e-mail goes to this address instead (demos with fictitious accounts)
 * @param baseUrl     link included in the e-mail to open the application
 * @param maxAttempts delivery attempts before a FALLIDO notification is left alone
 */
@ConfigurationProperties("app.mail")
public record MailSettings(boolean enabled, String from, String redirectTo, String baseUrl, int maxAttempts) {

    public MailSettings {
        if (maxAttempts < 1) {
            maxAttempts = 3;
        }
    }

    public boolean redirects() {
        return redirectTo != null && !redirectTo.isBlank();
    }
}
