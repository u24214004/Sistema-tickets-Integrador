package pe.edu.utp.tickets.notification;

public enum NotificationStatus {
    /** Stored, waiting to be sent. */
    PENDIENTE,
    ENVIADO,
    /** The SMTP server rejected it or was unreachable; retried up to the configured attempts. */
    FALLIDO,
    /** Mail is disabled (app.mail.enabled=false): kept as evidence, never sent. */
    OMITIDO
}
