package br.com.droneshop.atendimento.repository;

import java.util.List;

import br.com.droneshop.atendimento.model.AnexoAtendimento;
import io.quarkus.hibernate.orm.panache.PanacheRepository;
import jakarta.enterprise.context.ApplicationScoped;

@ApplicationScoped
public class AnexoAtendimentoRepository implements PanacheRepository<AnexoAtendimento> {

    /** Anexos ainda soltos do cliente, entre os ids informados. */
    public List<AnexoAtendimento> soltosDoCliente(List<Long> ids, Long idCliente) {
        return list("id in ?1 and cliente.id = ?2 and avaliacao is null and mensagem is null", ids, idCliente);
    }

    public List<AnexoAtendimento> daAvaliacao(Long idAvaliacao) {
        return list("avaliacao.id = ?1 order by id", idAvaliacao);
    }

    public List<AnexoAtendimento> daMensagem(Long idMensagem) {
        return list("mensagem.id = ?1 order by id", idMensagem);
    }
}
