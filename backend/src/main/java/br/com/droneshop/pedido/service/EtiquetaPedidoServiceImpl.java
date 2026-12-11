package br.com.droneshop.pedido.service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.multipdf.PDFMergerUtility;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.eclipse.microprofile.rest.client.inject.RestClient;
import org.jboss.logging.Logger;

import br.com.droneshop.administracao.service.ConfiguracaoLojaService;
import br.com.droneshop.exception.ConflitoException;
import br.com.droneshop.pedido.client.EtiquetaFreteClient;
import br.com.droneshop.pedido.client.RemetenteConfig;
import br.com.droneshop.pedido.mapper.PedidoResponseMapper;
import br.com.droneshop.pedido.model.Pedido;
import br.com.droneshop.util.Textos;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import jakarta.ws.rs.WebApplicationException;

@ApplicationScoped
public class EtiquetaPedidoServiceImpl implements EtiquetaPedidoService {

    private static final Logger LOG = Logger.getLogger(EtiquetaPedidoServiceImpl.class);
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();

    @Inject PedidoService pedidoService;
    @Inject ConfiguracaoLojaService configuracaoService;
    @Inject RemetenteConfig remetente;
    @Inject @RestClient EtiquetaFreteClient etiquetasFrete;

    @Override
    @Transactional
    public byte[] gerar(long idPedido) {
        var pedido = pedidoService.findById(idPedido);
        if (pedido.getEnderecoEntrega() == null)
            throw new ConflitoException("O pedido não tem endereço de entrega para gerar a etiqueta.");
        return gerar(pedido);
    }

    @Override
    @Transactional
    public byte[] gerarLote(List<Long> ids) {
        List<Pedido> pedidos = ids.stream().map(pedidoService::findById).toList();
        List<String> semEndereco = pedidos.stream().filter(p -> p.getEnderecoEntrega() == null)
                .map(p -> PedidoResponseMapper.numero(p.getId())).toList();
        if (!semEndereco.isEmpty())
            throw new ConflitoException("Pedidos sem endereço de entrega para a etiqueta: " + String.join(", ", semEndereco) + ".");

        var mesclador = new PDFMergerUtility();
        var pdf = new ByteArrayOutputStream();
        try (var lote = new PDDocument()) {
            for (Pedido pedido : pedidos) {
                try (var etiqueta = Loader.loadPDF(gerar(pedido))) {
                    mesclador.appendDocument(lote, etiqueta);
                }
            }
            lote.save(pdf);
            return pdf.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException("Não foi possível juntar as etiquetas.", e);
        }
    }

    private byte[] gerar(Pedido pedido) {
        String numero = PedidoResponseMapper.numero(pedido.getId());
        var entrega = pedido.getEntrega();
        String motivo = "etiqueta do Melhor Envio ainda indisponível";
        if (entrega != null && Textos.nuloSeVazio(entrega.getIdEtiquetaFrete()) != null
                && Textos.nuloSeVazio(entrega.getUrlEtiquetaFrete()) != null) {
            try {
                return baixarPdf(UUID.fromString(entrega.getIdEtiquetaFrete()));
            } catch (FalhaEtiqueta e) {
                motivo = e.getMessage();
            } catch (WebApplicationException e) {
                motivo = "Melhor Envio retornou HTTP " + e.getResponse().getStatus();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                motivo = "download interrompido";
            } catch (IOException | RuntimeException e) {
                motivo = "falha ao obter o PDF (" + e.getClass().getSimpleName() + ")";
            }
        }
        LOG.warnf("Pedido %s: usando etiqueta local (%s).", numero, motivo);
        return new EtiquetaLocal(pedido, numero, remetente, configuracaoService.buscar()).gerar();
    }

    private byte[] baixarPdf(UUID id) throws IOException, InterruptedException {
        var urls = etiquetasFrete.imprimirPdf(id);
        if (urls == null || urls.isEmpty() || Textos.nuloSeVazio(urls.getFirst()) == null)
            throw new FalhaEtiqueta("Melhor Envio não retornou a URL do PDF");

        var requisicao = HttpRequest.newBuilder(URI.create(urls.getFirst())).GET().build();
        var envio = HTTP.sendAsync(requisicao, HttpResponse.BodyHandlers.ofByteArray());
        HttpResponse<byte[]> resposta;
        try {
            resposta = envio.get(4, TimeUnit.SECONDS);
        } catch (TimeoutException e) {
            throw new FalhaEtiqueta("tempo limite do download excedido");
        } catch (ExecutionException e) {
            throw new FalhaEtiqueta("falha no download (" + e.getCause().getClass().getSimpleName() + ")");
        } finally {
            if (!envio.isDone())
                envio.cancel(true);
        }
        if (resposta.statusCode() != 200)
            throw new FalhaEtiqueta("download retornou HTTP " + resposta.statusCode());

        byte[] pdf = resposta.body();
        if (pdf.length < 4 || pdf[0] != '%' || pdf[1] != 'P' || pdf[2] != 'D' || pdf[3] != 'F')
            throw new FalhaEtiqueta("download não retornou um PDF");
        try (var documento = Loader.loadPDF(pdf)) {
            if (documento.getNumberOfPages() == 0 || documento.isEncrypted())
                throw new FalhaEtiqueta("download retornou um PDF sem páginas ou criptografado");
        }
        return pdf;
    }

    private static class FalhaEtiqueta extends IOException {
        FalhaEtiqueta(String motivo) {
            super(motivo);
        }
    }
}
