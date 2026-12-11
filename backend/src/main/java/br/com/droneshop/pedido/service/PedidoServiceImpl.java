package br.com.droneshop.pedido.service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.eclipse.microprofile.config.inject.ConfigProperty;

import br.com.droneshop.exception.ConflitoException;
import br.com.droneshop.exception.ResourceNotFoundException;
import br.com.droneshop.exception.ValidationException;
import br.com.droneshop.pagamento.model.MetodoPagamento;
import br.com.droneshop.pagamento.model.StatusPagamento;
import br.com.droneshop.pedido.dto.IndicadoresPedidoResponseDTO;
import br.com.droneshop.pedido.dto.PedidoFiltro;
import br.com.droneshop.identidade.model.Usuario;
import br.com.droneshop.identidade.repository.UsuarioRepository;
import br.com.droneshop.model.OrigemRegistro;
import br.com.droneshop.pedido.dto.ResumoStatusPedidoResponseDTO;
import br.com.droneshop.pedido.dto.StatusPedidoRequestDTO;
import br.com.droneshop.pedido.model.HistoricoStatusPedido;
import br.com.droneshop.pedido.model.Pedido;
import br.com.droneshop.pedido.model.StatusPedido;
import br.com.droneshop.pedido.repository.PedidoRepository;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Event;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;

@ApplicationScoped
public class PedidoServiceImpl implements PedidoService {

    @ConfigProperty(name = "aeria.pedido.prazo-pagamento-dias")
    int prazoPagamentoDias;

    @Inject
    Event<StatusPedidoAlterado> statusAlterado;


    // "AER-000123", "aer123", "#AER-000123" ou só "123"
    private static final Pattern NUMERO_PEDIDO = Pattern.compile("(?i)^#?(?:AER-?)?0*(\\d{1,18})$");

    @Inject
    PedidoRepository pedidoRepository;

    @Inject
    UsuarioRepository usuarioRepository;

    @Override
    public PedidoFiltro filtro(String idStatus, String dataInicio, String dataFim, String busca,
            String idMetodoPagamento) {
        StatusPedido status = null;
        if (temTexto(idStatus)) {
            try {
                status = StatusPedido.valueOf(Long.valueOf(idStatus.trim()));
            } catch (NumberFormatException e) {
                status = null;
            }
            if (status == null)
                throw ValidationException.of("idStatus", "Status de pedido inexistente.");
        }

        LocalDate inicio = data(dataInicio, "dataInicio");
        LocalDate fim = data(dataFim, "dataFim");
        if (inicio != null && fim != null && fim.isBefore(inicio))
            throw ValidationException.of("dataFim", "A data final não pode ser anterior à inicial.");

        MetodoPagamento metodo = null;
        if (temTexto(idMetodoPagamento)) {
            try {
                metodo = MetodoPagamento.valueOf(Long.valueOf(idMetodoPagamento.trim()));
            } catch (NumberFormatException e) {
                metodo = null;
            }
            if (metodo == null)
                throw ValidationException.of("idMetodoPagamento", "Método de pagamento inexistente.");
        }

        String nome = null;
        Long idBusca = null;
        String documento = null;
        if (temTexto(busca)) {
            nome = busca.trim();
            // CPF (11) ou CNPJ (14) com ou sem máscara: o documento é gravado só com dígitos
            String digitos = nome.replaceAll("\\D", "");
            if (digitos.length() == 11 || digitos.length() == 14)
                documento = digitos;
            Matcher m = NUMERO_PEDIDO.matcher(nome);
            if (m.matches())
                idBusca = Long.valueOf(m.group(1));
        }

        return new PedidoFiltro(status,
                inicio == null ? null : inicio.atStartOfDay(),
                fim == null ? null : fim.plusDays(1).atStartOfDay(),
                nome, idBusca, documento, metodo);
    }

    @Override
    public List<Pedido> findComFiltro(PedidoFiltro filtro, int page, int pageSize) {
        return pedidoRepository.findComFiltro(filtro).page(page, pageSize).list();
    }

    @Override
    public long countComFiltro(PedidoFiltro filtro) {
        return pedidoRepository.findComFiltro(filtro).count();
    }

    @Override
    public IndicadoresPedidoResponseDTO indicadores() {
        Map<StatusPedido, Long> contagem = pedidoRepository.contarPorStatus();
        var desde = java.time.LocalDateTime.now().minusDays(30);
        var prazos = pedidoRepository.enviosEntregues(desde).stream()
                .mapToDouble(l -> java.time.Duration.between((java.time.LocalDateTime) l[0],
                        (java.time.LocalDateTime) l[1]).toMinutes() / (60.0 * 24))
                .average();
        Double prazo = prazos.isPresent() ? Math.round(prazos.getAsDouble() * 10) / 10.0 : null;
        return new IndicadoresPedidoResponseDTO(
                contagem.getOrDefault(StatusPedido.PAGO, 0L),
                new IndicadoresPedidoResponseDTO.AguardandoPagamento(
                        contagem.getOrDefault(StatusPedido.PENDENTE, 0L), pedidoRepository.valorEmAberto()),
                new IndicadoresPedidoResponseDTO.EmTransito(contagem.getOrDefault(StatusPedido.ENVIADO, 0L), prazo),
                pedidoRepository.devolucoesAbertas());
    }

    @Override
    public List<ResumoStatusPedidoResponseDTO> resumoPorStatus() {
        Map<StatusPedido, Long> contagem = pedidoRepository.contarPorStatus();
        return Arrays.stream(StatusPedido.values())
                .map(s -> new ResumoStatusPedidoResponseDTO(s, contagem.getOrDefault(s, 0L)))
                .toList();
    }

    @Override
    public Pedido findById(long id) {
        Pedido pedido = pedidoRepository.findById(id);
        if (pedido == null)
            throw new ResourceNotFoundException("Pedido não encontrado.");
        return pedido;
    }

    @Override
    @Transactional
    public void alterarStatus(long id, StatusPedidoRequestDTO dto, long idAutor) {
        Pedido pedido = pedidoRepository.porIdComBloqueio(id);
        if (pedido == null)
            throw new ResourceNotFoundException("Pedido não encontrado.");
        StatusPedido novo = dto == null ? null : StatusPedido.valueOf(dto.idStatus());
        if (novo == null)
            throw ValidationException.of("idStatus", "Status de pedido inexistente.");

        StatusPedido atual = pedido.getStatus();
        if (!atual.podeIrPara(novo))
            throw new ConflitoException(
                    "O pedido não pode passar de " + atual.getNome() + " para " + novo.getNome() + ".");

        Usuario autor = usuarioRepository.findById(idAutor);
        if (autor == null)
            throw new ResourceNotFoundException("Usuário não encontrado.");

        HistoricoStatusPedido historico = new HistoricoStatusPedido();
        historico.setPedido(pedido);
        historico.setStatusAnterior(atual);
        historico.setStatusNovo(novo);
        historico.setOrigem(OrigemRegistro.MANUAL);
        historico.setAutor(autor);
        historico.setObservacao(dto.observacao());

        pedido.setStatus(novo);
        pedido.getHistorico().add(historico);
        statusAlterado.fire(new StatusPedidoAlterado(pedido, atual, novo));
    }

    @Override
    @Transactional
    public void mudarSemAutor(Pedido pedido, StatusPedido novo, OrigemRegistro origem, String observacao) {
        StatusPedido atual = pedido.getStatus();
        if (atual == novo)
            return;
        if (!atual.podeIrPara(novo))
            throw new ConflitoException(
                    "O pedido não pode passar de " + atual.getNome() + " para " + novo.getNome() + ".");
        HistoricoStatusPedido historico = new HistoricoStatusPedido();
        historico.setPedido(pedido);
        historico.setStatusAnterior(atual);
        historico.setStatusNovo(novo);
        historico.setOrigem(origem);
        historico.setObservacao(observacao);
        pedido.setStatus(novo);
        pedido.getHistorico().add(historico);
        statusAlterado.fire(new StatusPedidoAlterado(pedido, atual, novo));
    }

    @Override
    public List<HistoricoStatusPedido> historico(long id) {
        return findById(id).getHistorico();
    }

    @Override
    @Transactional
    public int cancelarVencidos(LocalDateTime referencia) {
        LocalDateTime limite = referencia.minusDays(prazoPagamentoDias);
        int processados = 0;
        for (Pedido pedido : pedidoRepository.pendentesCriadosAntesComBloqueio(limite)) {
            if (pedido.getPagamentos().stream().anyMatch(p -> p.getStatus() == StatusPagamento.APROVADO))
                continue;
            mudarSemAutor(pedido, StatusPedido.CANCELADO, OrigemRegistro.SISTEMA, "Prazo de pagamento vencido");
            processados++;
        }
        return processados;
    }

    private static boolean temTexto(String s) {
        return s != null && !s.isBlank();
    }

    private static LocalDate data(String valor, String campo) {
        if (!temTexto(valor))
            return null;
        try {
            return LocalDate.parse(valor.trim());
        } catch (DateTimeParseException e) {
            throw ValidationException.of(campo, "Data inválida; use o formato AAAA-MM-DD.");
        }
    }
}
