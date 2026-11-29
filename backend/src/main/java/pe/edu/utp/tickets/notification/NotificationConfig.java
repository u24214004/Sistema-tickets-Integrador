package pe.edu.utp.tickets.notification;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;

/** E-mails are sent on Spring Boot's task executor and failed ones are retried on a schedule. */
@Configuration
@EnableAsync
@EnableScheduling
@EnableConfigurationProperties(MailSettings.class)
public class NotificationConfig {
}
