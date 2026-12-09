package br.com.droneshop.catalogo.service;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Map;

import io.quarkus.logging.Log;
import io.quarkus.runtime.StartupEvent;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;

/**
 * As fotos dos produtos de exemplo e os logos da carga ficam em resources/midias-carga e vão
 * para o armazenamento de mídias na subida, só quando ainda não estão lá.
 */
@ApplicationScoped
public class CargaMidias {

    static final String PASTA = "midias-carga/";

    static final List<String> ARQUIVOS = List.of(
            "3f6c2a10-8b4e-4c1d-9a7e-0f1a2b3c4d01.webp",
            "3f6c2a10-8b4e-4c1d-9a7e-0f1a2b3c4d02.webp",
            "3f6c2a10-8b4e-4c1d-9a7e-0f1a2b3c4d03.webp",
            "3f6c2a10-8b4e-4c1d-9a7e-0f1a2b3c4d04.webp",
            "3f6c2a10-8b4e-4c1d-9a7e-0f1a2b3c4d05.webp",
            "3f6c2a10-8b4e-4c1d-9a7e-0f1a2b3c4d06.webp",
            "3f6c2a10-8b4e-4c1d-9a7e-0f1a2b3c4d07.webp",
            "3f6c2a10-8b4e-4c1d-9a7e-0f1a2b3c4d08.webp",
            "3f6c2a10-8b4e-4c1d-9a7e-0f1a2b3c4d09.webp",
            "3f6c2a10-8b4e-4c1d-9a7e-0f1a2b3c4d10.webp",
            "3f6c2a10-8b4e-4c1d-9a7e-0f1a2b3c4d11.webp",
            "3f6c2a10-8b4e-4c1d-9a7e-0f1a2b3c4d12.webp",
            "3f6c2a10-8b4e-4c1d-9a7e-0f1a2b3c4d13.webp",
            "3f6c2a10-8b4e-4c1d-9a7e-0f1a2b3c4d14.webp",
            "3f6c2a10-8b4e-4c1d-9a7e-0f1a2b3c4d24.webp",
            "3f6c2a10-8b4e-4c1d-9a7e-0f1a2b3c4d25.webp",
            "3f6c2a10-8b4e-4c1d-9a7e-0f1a2b3c4d26.webp",
            "3f6c2a10-8b4e-4c1d-9a7e-0f1a2b3c4d27.webp",
            "3f6c2a10-8b4e-4c1d-9a7e-0f1a2b3c4d28.webp",
            "3f6c2a10-8b4e-4c1d-9a7e-0f1a2b3c4d29.webp",
            "3f6c2a10-8b4e-4c1d-9a7e-0f1a2b3c4d30.webp",
            "3f6c2a10-8b4e-4c1d-9a7e-0f1a2b3c4d31.webp",
            "3f6c2a10-8b4e-4c1d-9a7e-0f1a2b3c4d32.webp",
            "3f6c2a10-8b4e-4c1d-9a7e-0f1a2b3c4d33.webp",
            "3f6c2a10-8b4e-4c1d-9a7e-0f1a2b3c4d34.webp",
            "3f6c2a10-8b4e-4c1d-9a7e-0f1a2b3c4d35.webp",
            "3f6c2a10-8b4e-4c1d-9a7e-0f1a2b3c4d36.webp",
            "3f6c2a10-8b4e-4c1d-9a7e-0f1a2b3c4d37.webp",
            "3f6c2a10-8b4e-4c1d-9a7e-0f1a2b3c4d38.webp",
            "3f6c2a10-8b4e-4c1d-9a7e-0f1a2b3c4d39.webp",
            "3f6c2a10-8b4e-4c1d-9a7e-0f1a2b3c4d40.webp",
            "3f6c2a10-8b4e-4c1d-9a7e-0f1a2b3c4d41.webp",
            "3f6c2a10-8b4e-4c1d-9a7e-0f1a2b3c4d42.webp",
            "3f6c2a10-8b4e-4c1d-9a7e-0f1a2b3c4d43.webp",
            "3f6c2a10-8b4e-4c1d-9a7e-0f1a2b3c4d44.webp",
            "3f6c2a10-8b4e-4c1d-9a7e-0f1a2b3c4d45.webp",
            "3f6c2a10-8b4e-4c1d-9a7e-0f1a2b3c4d46.webp",
            "3f6c2a10-8b4e-4c1d-9a7e-0f1a2b3c4d47.webp",
            "3f6c2a10-8b4e-4c1d-9a7e-0f1a2b3c4d48.webp",
            "3f6c2a10-8b4e-4c1d-9a7e-0f1a2b3c4d49.webp",
            "3f6c2a10-8b4e-4c1d-9a7e-0f1a2b3c4d50.webp",
            "3f6c2a10-8b4e-4c1d-9a7e-0f1a2b3c4d51.webp",
            "3f6c2a10-8b4e-4c1d-9a7e-0f1a2b3c4d52.webp",
            "3f6c2a10-8b4e-4c1d-9a7e-0f1a2b3c4d53.webp",
            "3f6c2a10-8b4e-4c1d-9a7e-0f1a2b3c4d54.webp",
            "3f6c2a10-8b4e-4c1d-9a7e-0f1a2b3c4d55.webp",
            "3f6c2a10-8b4e-4c1d-9a7e-0f1a2b3c4d56.webp",
            "3f6c2a10-8b4e-4c1d-9a7e-0f1a2b3c4d57.webp",
            "3f6c2a10-8b4e-4c1d-9a7e-0f1a2b3c4d58.webp",
            "3f6c2a10-8b4e-4c1d-9a7e-0f1a2b3c4d59.webp",
            "3f6c2a10-8b4e-4c1d-9a7e-0f1a2b3c4d60.webp",
            "3f6c2a10-8b4e-4c1d-9a7e-0f1a2b3c4d61.webp",
            "3f6c2a10-8b4e-4c1d-9a7e-0f1a2b3c4d62.webp",
            "3f6c2a10-8b4e-4c1d-9a7e-0f1a2b3c4d63.webp",
            "3f6c2a10-8b4e-4c1d-9a7e-0f1a2b3c4d64.webp",
            "3f6c2a10-8b4e-4c1d-9a7e-0f1a2b3c4d65.svg");

    /**
     * Produtos com a mesma foto: o arquivo do produto (chave) é gravado a partir de outra foto de
     * midias-carga/ (valor). Cada produto continua com o seu arquivo no armazenamento, para a exclusão
     * de uma mídia não apagar a foto de outro; só o repositório guarda uma cópia.
     */
    static final Map<String, String> MESMA_FOTO = Map.of(
            "3f6c2a10-8b4e-4c1d-9a7e-0f1a2b3c4d02.webp", "3f6c2a10-8b4e-4c1d-9a7e-0f1a2b3c4d01.webp",
            "3f6c2a10-8b4e-4c1d-9a7e-0f1a2b3c4d03.webp", "3f6c2a10-8b4e-4c1d-9a7e-0f1a2b3c4d01.webp",
            "3f6c2a10-8b4e-4c1d-9a7e-0f1a2b3c4d05.webp", "3f6c2a10-8b4e-4c1d-9a7e-0f1a2b3c4d04.webp");

    @Inject
    MidiaProdutoService midias;

    void aoSubir(@Observes StartupEvent evento) {
        int gravados = 0;
        for (String nome : ARQUIVOS) {
            try (InputStream in = Thread.currentThread().getContextClassLoader()
                    .getResourceAsStream(PASTA + MESMA_FOTO.getOrDefault(nome, nome))) {
                if (in == null) {
                    Log.warnf("Arquivo de mídia da carga ausente: %s", nome);
                    continue;
                }
                if (midias.gravarCargaSeAusente(nome, in.readAllBytes()))
                    gravados++;
            } catch (IOException | RuntimeException e) {
                Log.warnf(e, "Não foi possível copiar o arquivo de mídia da carga %s", nome);
            }
        }
        if (gravados > 0)
            Log.infof("Arquivos de mídia da carga de dados copiados: %d", gravados);
    }
}
