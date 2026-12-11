package br.com.droneshop.pedido.service;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

import org.eclipse.microprofile.config.inject.ConfigProperty;

import br.com.droneshop.exception.ConflitoException;
import br.com.droneshop.exception.ResourceNotFoundException;
import br.com.droneshop.pedido.mapper.PedidoResponseMapper;
import br.com.droneshop.pedido.model.ItemPedido;
import br.com.droneshop.pedido.model.NotaFiscal;
import br.com.droneshop.pedido.model.Pedido;
import br.com.droneshop.pedido.model.SituacaoNotaFiscal;
import br.com.droneshop.pedido.model.StatusPedido;
import br.com.droneshop.pedido.model.TipoOrigemNota;
import br.com.droneshop.pedido.repository.NotaFiscalRepository;
import br.com.droneshop.pedido.repository.PedidoRepository;
import br.com.droneshop.util.Textos;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.persistence.LockModeType;
import jakarta.transaction.Transactional;

@ApplicationScoped
public class NotaFiscalService {

    static final String SERIE = "1";
    // CNPJ fictício da loja (projeto de estudo); UF 17 = Tocantins
    static final String CNPJ_EMITENTE = "12345678000195";
    static final String UF = "17";

    private static final SecureRandom ALEATORIO = new SecureRandom();

    @Inject
    NotaFiscalRepository notas;

    @Inject
    PedidoRepository pedidos;

    @Inject
    NotaFiscalExternaService externa;

    @ConfigProperty(name = "aeria.nfe.arquivos-locais")
    boolean arquivosLocais;

    @ConfigProperty(name = "aeria.nfe.emitente-cnpj")
    Optional<String> emitenteCnpj;

    @ConfigProperty(name = "aeria.nfe.ncm")
    String ncmPadrao;

    public static int dv(String chave43) {
        int soma = 0, peso = 2;
        for (int i = chave43.length() - 1; i >= 0; i--) {
            soma += (chave43.charAt(i) - '0') * peso;
            peso = peso == 9 ? 2 : peso + 1;
        }
        int resto = soma % 11;
        return resto < 2 ? 0 : 11 - resto;
    }

    private Pedido pedido(Long id) {
        Pedido p = pedidos.findById(id);
        if (p == null)
            throw new ResourceNotFoundException("Pedido não encontrado.");
        return p;
    }

    @Transactional
    public NotaFiscal emitirVenda(Long idPedido) {
        NotaFiscal nota = emitirVendaSeAusente(idPedido);
        if (nota == null)
            throw new ConflitoException("A nota de venda deste pedido já foi emitida.");
        return nota;
    }

    @Transactional
    public void emitirVendaPelaFila(Long idPedido) {
        emitirVendaSeAusente(idPedido);
    }

    private NotaFiscal emitirVendaSeAusente(Long idPedido) {
        Pedido p = pedidos.find("id", idPedido).withLock(LockModeType.PESSIMISTIC_WRITE).firstResult();
        if (p == null)
            throw new ResourceNotFoundException("Pedido não encontrado.");
        if (notas.existeVendaSemRejeicao(p.getId()))
            return null;
        if (p.getStatus() == StatusPedido.PENDENTE || p.getStatus() == StatusPedido.CANCELADO)
            throw new ConflitoException("A nota de venda só sai depois do pagamento.");
        if (!externa.configurada())
            return emitir(p, TipoOrigemNota.VENDA, null);

        NotaFiscal nota = new NotaFiscal();
        nota.setPedido(p);
        nota.setTipoOrigem(TipoOrigemNota.VENDA);
        nota.setIdExterno(externa.emitir(p, notas.quantidadeVendas(p.getId()) + 1));
        nota.setSituacao(SituacaoNotaFiscal.PROCESSANDO);
        return salvar(nota);
    }

    /** Nota de devolução, gerada pelo fluxo de devolução (#37). */
    @Transactional
    public NotaFiscal emitirDevolucao(Pedido p, Long idDevolucao) {
        return emitir(p, TipoOrigemNota.DEVOLUCAO, idDevolucao);
    }

    private NotaFiscal emitir(Pedido p, TipoOrigemNota tipo, Long idDevolucao) {
        LocalDateTime agora = LocalDateTime.now();
        long numero = notas.ultimoNumero(SERIE) + 1;
        String chave43 = UF + agora.format(DateTimeFormatter.ofPattern("yyMM")) + CNPJ_EMITENTE + "55"
                + String.format("%03d", Integer.parseInt(SERIE)) + String.format("%09d", numero) + "1"
                + String.format("%08d", ALEATORIO.nextInt(100_000_000));
        NotaFiscal n = new NotaFiscal();
        n.setPedido(p);
        n.setTipoOrigem(tipo);
        n.setNumero(String.valueOf(numero));
        n.setSerie(SERIE);
        n.setChaveAcesso(chave43 + dv(chave43));
        n.setDataEmissao(agora);
        n.setIdDevolucao(idDevolucao);
        return salvar(n);
    }

    private NotaFiscal salvar(NotaFiscal nota) {
        notas.persist(nota);
        nota.setXmlUrl("/notas-fiscais/" + nota.getId() + "/xml");
        nota.setDanfeUrl("/notas-fiscais/" + nota.getId() + "/danfe");
        return nota;
    }

    public NotaFiscal buscar(Long id) {
        NotaFiscal n = notas.findById(id);
        if (n == null)
            throw new ResourceNotFoundException("Nota fiscal não encontrada.");
        return n;
    }

    public List<NotaFiscal> doPedido(Long idPedido) {
        return notas.doPedido(pedido(idPedido).getId());
    }

    public record Arquivo(String numero, Supplier<byte[]> conteudo) {
        public byte[] baixar() {
            return conteudo.get();
        }
    }

    public Arquivo prepararArquivo(NotaFiscal n, boolean pdf) {
        verificarArquivoDisponivel(n);
        String idExterno = n.getIdExterno();
        if (!arquivosLocais && idExterno != null)
            return new Arquivo(n.getNumero(), () -> externa.arquivo(idExterno, pdf));

        byte[] bytes = pdf ? danfeSimulado(n) : xmlSimulado(n);
        return new Arquivo(n.getNumero(), () -> bytes);
    }

    private byte[] xmlSimulado(NotaFiscal n) {
        Pedido p = n.getPedido();
        StringBuilder x = new StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");
        x.append("<!-- NF-e simulada: projeto de estudo, sem validade fiscal -->\n");
        x.append("<nfeProc><NFe><infNFe Id=\"NFe").append(n.getChaveAcesso()).append("\">");
        x.append("<ide><serie>").append(n.getSerie()).append("</serie><nNF>").append(n.getNumero())
                .append("</nNF><tpNF>").append(n.getTipoOrigem() == TipoOrigemNota.VENDA ? 1 : 0)
                .append("</tpNF><dhEmi>").append(n.getDataEmissao()).append("</dhEmi></ide>");
        x.append("<emit><CNPJ>").append(escapar(cnpjEmitente(n))).append("</CNPJ><xNome>Aeria Drones</xNome></emit>");
        x.append("<dest>");
        String documento = p.documentoDestinatario();
        if (Textos.nuloSeVazio(documento) != null) {
            String campo = documento.length() == 14 ? "CNPJ" : "CPF";
            x.append('<').append(campo).append('>').append(escapar(documento)).append("</").append(campo).append('>');
        }
        x.append("<xNome>").append(escapar(nomeDestinatario(p))).append("</xNome></dest>");
        int i = 1;
        for (ItemPedido item : p.getItens()) {
            x.append("<det nItem=\"").append(i++).append("\"><prod><cProd>").append(escapar(item.getProduto().getSku()))
                    .append("</cProd><xProd>").append(escapar(item.getProduto().getNome()))
                    .append("</xProd><NCM>").append(escapar(ncm(item))).append("</NCM><qCom>")
                    .append(item.getQuantidade()).append("</qCom><vUnCom>").append(item.getPrecoUnitarioCongelado())
                    .append("</vUnCom><vProd>").append(valorItem(item)).append("</vProd></prod></det>");
        }
        x.append("<total><vFrete>").append(p.getValorFrete()).append("</vFrete><vNF>").append(p.getValorTotal())
                .append("</vNF></total></infNFe></NFe></nfeProc>\n");
        return x.toString().getBytes(StandardCharsets.UTF_8);
    }

    private byte[] danfeSimulado(NotaFiscal n) {
        Pedido p = n.getPedido();
        List<String> linhas = new ArrayList<>();
        linhas.add("DANFE simulado - sem valor fiscal");
        linhas.add("Emitente: Aeria Drones - CNPJ " + cnpjEmitente(n));
        linhas.add("NF-e " + n.getNumero() + " série " + n.getSerie() + " ("
                + (n.getTipoOrigem() == TipoOrigemNota.VENDA ? "venda" : "devolução") + ")");
        linhas.add("Chave: " + n.getChaveAcesso());
        linhas.add("Pedido " + PedidoResponseMapper.numero(p.getId()));
        linhas.add("Destinatário: " + nomeDestinatario(p));
        String documento = p.documentoDestinatario();
        if (Textos.nuloSeVazio(documento) != null)
            linhas.add((documento.length() == 14 ? "CNPJ: " : "CPF: ") + documento);
        linhas.add("");
        for (ItemPedido item : p.getItens()) {
            linhas.add(item.getProduto().getNome());
            linhas.add("NCM " + ncm(item) + " | " + item.getQuantidade() + " x R$ "
                    + item.getPrecoUnitarioCongelado() + " = R$ " + valorItem(item));
        }
        linhas.add("");
        linhas.add("Frete: R$ " + p.getValorFrete());
        linhas.add("Total: R$ " + p.getValorTotal());
        return PdfEtiqueta.gerarDocumento(linhas);
    }

    private String cnpjEmitente(NotaFiscal nota) {
        return nota.getIdExterno() == null ? CNPJ_EMITENTE : emitenteCnpj.orElse(CNPJ_EMITENTE);
    }

    private String ncm(ItemPedido item) {
        String codigo = Textos.nuloSeVazio(item.getProduto().getNcm());
        return codigo == null ? ncmPadrao : codigo;
    }

    private static String nomeDestinatario(Pedido pedido) {
        var endereco = pedido.getEnderecoEntrega();
        String nome = endereco == null ? null : Textos.nuloSeVazio(endereco.getDestinatario());
        return nome == null ? pedido.getCliente().getNome() : nome;
    }

    private static BigDecimal valorItem(ItemPedido item) {
        return item.getPrecoUnitarioCongelado().multiply(BigDecimal.valueOf(item.getQuantidade()));
    }

    private static void verificarArquivoDisponivel(NotaFiscal nota) {
        if (nota.getSituacao() == SituacaoNotaFiscal.PROCESSANDO)
            throw new ConflitoException("A nota fiscal ainda está em processamento.");
        if (nota.getSituacao() == SituacaoNotaFiscal.REJEITADA)
            throw new ConflitoException("A nota fiscal foi rejeitada.");
    }

    private static String escapar(String s) {
        return s == null ? "" : s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }
}
