package edu.nju.jap.service.support;

import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.stereotype.Component;
import jakarta.mail.Session;
import jakarta.mail.NoSuchProviderException;

import java.util.Locale;
import java.util.Properties;

@Component
public class SmtpSenderFactory {
    public JavaMailSender create(EffectiveMailSettings settings) {
        JavaMailSenderImpl sender = new JavaMailSenderImpl();
        sender.setHost(settings.smtpHost()); sender.setPort(settings.smtpPort()); sender.setDefaultEncoding("UTF-8");
        if (settings.smtpAuth()) {
            sender.setUsername(settings.smtpUsername()); sender.setPassword(settings.password());
        }
        Properties properties = sender.getJavaMailProperties();
        properties.setProperty("mail.smtp.auth", String.valueOf(settings.smtpAuth()));
        properties.setProperty("mail.smtp.ssl.enable", String.valueOf("SSL".equals(settings.securityMode())));
        properties.setProperty("mail.smtp.starttls.enable", String.valueOf("STARTTLS".equals(settings.securityMode())));
        properties.setProperty("mail.smtp.starttls.required", String.valueOf("STARTTLS".equals(settings.securityMode())));
        secureTransport(properties, "smtp");
        return sender;
    }

    /** Keep custom/mock senders' contracts; adapt the standard configured Bean without mutating it. */
    public JavaMailSender environment(JavaMailSender original, EffectiveMailSettings settings) {
        if (settings.smtpAuth() || original == null || original.getClass() != JavaMailSenderImpl.class) return original;
        JavaMailSenderImpl source = (JavaMailSenderImpl) original;
        Properties properties = new Properties();
        Session originalSession = source.getSession();
        // A fresh Session must not retain an Authenticator or cached PasswordAuthentication.
        for (String key : originalSession.getProperties().stringPropertyNames()) {
            if (!credentialProperty(key)) properties.setProperty(key, originalSession.getProperty(key));
        }
        // JavaMail also accepts non-string options such as a configured SocketFactory.
        for (var entry : originalSession.getProperties().entrySet()) {
            if (entry.getKey() instanceof String key && !credentialProperty(key))
                properties.put(key, entry.getValue());
        }
        String protocol = source.getProtocol();
        if (protocol == null) protocol = originalSession.getProperty("mail.transport.protocol");
        if (protocol == null) protocol = JavaMailSenderImpl.DEFAULT_PROTOCOL;
        properties.setProperty("mail." + protocol + ".auth", "false");
        secureTransport(properties, protocol);
        Session session = Session.getInstance(properties);
        try { session.setProvider(originalSession.getProvider(protocol)); }
        catch (NoSuchProviderException ex) { throw new IllegalStateException("Recovery email delivery failed"); }
        JavaMailSenderImpl sender = new JavaMailSenderImpl();
        sender.setSession(session);
        sender.setHost(source.getHost()); sender.setPort(source.getPort()); sender.setProtocol(protocol);
        sender.setDefaultEncoding(source.getDefaultEncoding()); sender.setDefaultFileTypeMap(source.getDefaultFileTypeMap());
        return sender;
    }

    private boolean credentialProperty(String key) {
        String lower = key.toLowerCase(Locale.ROOT);
        return lower.endsWith(".user") || lower.endsWith(".password") || lower.endsWith(".authorizationid");
    }

    private void secureTransport(Properties properties, String protocol) {
        String prefix = "mail." + protocol + ".";
        properties.setProperty(prefix + "connectiontimeout", "5000");
        properties.setProperty(prefix + "timeout", "5000");
        properties.setProperty(prefix + "writetimeout", "5000");
        properties.setProperty(prefix + "ssl.checkserveridentity", "true");
        properties.setProperty("mail.debug", "false");
    }
}
