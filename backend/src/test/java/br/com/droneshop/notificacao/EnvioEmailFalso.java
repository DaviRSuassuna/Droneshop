package br.com.droneshop.notificacao;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

import br.com.droneshop.notificacao.service.EnvioEmail;
import io.quarkus.test.Mock;
import jakarta.enterprise.context.ApplicationScoped;

@Mock
@ApplicationScoped
public class EnvioEmailFalso extends EnvioEmail {

    private final ConcurrentMap<String, Integer> falhas = new ConcurrentHashMap<>();

    @Override
    public void enviar(String para, String assunto, String html) {
        if (para.contains("falha-envio")) {
            falhas.merge(para, 1, Integer::sum);
            throw new IllegalStateException("Falha simulada no envio de e-mail");
        }
        super.enviar(para, assunto, html);
    }

    public int tentativasComFalha(String para) {
        return falhas.getOrDefault(para, 0);
    }
}
