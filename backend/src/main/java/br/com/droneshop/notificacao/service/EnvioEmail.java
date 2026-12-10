package br.com.droneshop.notificacao.service;

import io.quarkus.mailer.Mail;
import io.quarkus.mailer.Mailer;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

@ApplicationScoped
public class EnvioEmail {

    @Inject
    Mailer mailer;

    public void enviar(String para, String assunto, String html) {
        mailer.send(Mail.withHtml(para, assunto, html));
    }
}
