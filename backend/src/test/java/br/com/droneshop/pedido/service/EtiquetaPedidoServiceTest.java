package br.com.droneshop.pedido.service;

import static org.junit.jupiter.api.Assertions.*;
import java.io.IOException;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import br.com.droneshop.administracao.dto.ConfiguracaoLojaRequestDTO;
import br.com.droneshop.administracao.model.ConfiguracaoLoja;
import br.com.droneshop.administracao.service.ConfiguracaoLojaService;
import br.com.droneshop.exception.ConflitoException;
import br.com.droneshop.pedido.client.RemetenteConfig;
import br.com.droneshop.pedido.model.EnderecoPedido;
import br.com.droneshop.pedido.model.Pedido;
import io.smallrye.config.SmallRyeConfigBuilder;

@Tag("issue-61")
class EtiquetaPedidoServiceTest {
    @Test
    void usaRemetenteConfiguradoEEnderecoCongelado() throws IOException {
        String texto = textoPdf(service(pedido("Cliente fictício")).gerar(7));
        assertTrue(texto.contains("Cliente fictício"));
        assertTrue(texto.contains("Rua de teste, 10"));
        assertTrue(texto.contains("Remetente fictício"));
        assertTrue(texto.contains("77001-000"));
        assertTrue(texto.contains("AER-000007"));
    }

    private Pedido pedido(String destinatario) {
        var pedido = new Pedido();
        pedido.setId(7L);
        var endereco = new EnderecoPedido();
        endereco.setDestinatario(destinatario);
        endereco.setLogradouro("Rua de teste");
        endereco.setNumero("10");
        endereco.setBairro("Centro");
        endereco.setCidade("Palmas");
        endereco.setUf("TO");
        endereco.setCep("77001002");
        pedido.setEnderecoEntrega(endereco);
        return pedido;
    }

    @Test
    void semEnderecoRespondeConflito() {
        assertThrows(ConflitoException.class, () -> service(new Pedido()).gerar(7));
    }

    @Test
    void pdfPreservaCaracteresEspeciaisENormalizaQuebrasDeLinha() throws IOException {
        var pedido = pedido("João (teste) \\ exemplo\nlinha");
        assertTrue(textoPdf(service(pedido).gerar(7)).contains("João (teste) \\ exemplo linha"));
    }

    private String textoPdf(byte[] bytes) throws IOException {
        try (var pdf = Loader.loadPDF(bytes)) {
            assertEquals(1, pdf.getNumberOfPages());
            return new PDFTextStripper().getText(pdf);
        }
    }

    private EtiquetaPedidoServiceImpl service(Pedido pedido) {
        var service = new EtiquetaPedidoServiceImpl();
        service.remetente = new SmallRyeConfigBuilder().withMapping(RemetenteConfig.class)
                .build().getConfigMapping(RemetenteConfig.class);
        service.pedidoService = new PedidoServiceImpl() {
            @Override public Pedido findById(long id) { return pedido; }
        };
        service.configuracaoService = new ConfiguracaoLojaService() {
            @Override public ConfiguracaoLoja buscar() {
                var c = new ConfiguracaoLoja();
                c.setRemetentePadrao("Remetente fictício");
                c.setCepOrigemFrete("77001000");
                return c;
            }
            @Override public void atualizar(ConfiguracaoLojaRequestDTO dto) { throw new UnsupportedOperationException(); }
        };
        return service;
    }
}
