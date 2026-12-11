package br.com.droneshop.catalogo.service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.util.List;

import org.eclipse.microprofile.config.inject.ConfigProperty;

import io.agroal.api.AgroalDataSource;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.runtime.StartupEvent;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;

@ApplicationScoped
public class CargaDemo {

    @Inject
    AgroalDataSource banco;

    @ConfigProperty(name = "aeria.dados.demonstracao", defaultValue = "false")
    boolean habilitada;

    void aoSubir(@Observes @Priority(100) StartupEvent evento) {
        if (habilitada)
            QuarkusTransaction.requiringNew().run(this::carregar);
    }

    private void carregar() {
        try (var conexao = banco.getConnection(); var comando = conexao.createStatement()) {
            comando.execute("lock table produto in share row exclusive mode");
            try (var resultado = comando.executeQuery("select 1 from produto limit 1")) {
                if (resultado.next())
                    return;
            }

            // A V2 do Flyway já carrega as localidades.
            for (String script : List.of("import.sql", "import-b.sql", "import-a.sql")) {
                try (var arquivo = CargaDemo.class.getResourceAsStream("/" + script)) {
                    if (arquivo == null)
                        throw new IOException("Script de demonstração ausente: " + script);
                    comando.execute(new String(arquivo.readAllBytes(), StandardCharsets.UTF_8));
                }
            }

            // configuracao_loja é a única tabela com identity que recebe um ID explícito.
            comando.execute("""
                    select setval('configuracao_loja_id_seq', greatest(
                        (select last_value from configuracao_loja_id_seq),
                        (select max(id) from configuracao_loja)
                    ))
                    """);
        } catch (IOException | SQLException e) {
            throw new IllegalStateException("Não foi possível aplicar a carga de demonstração.", e);
        }
    }
}
