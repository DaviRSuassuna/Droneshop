package br.com.droneshop.catalogo.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import br.com.droneshop.model.DefaultEntity;
import br.com.droneshop.pedido.model.DescontoPedido;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;

@Entity
@Table(name = "promocao")
public class Promocao extends DefaultEntity {

    @Column(nullable = false, length = 120)
    private String nome;

    @Column(nullable = false)
    private EscopoPromocao escopo;

    @Column(nullable = false, name = "data_inicio")
    private LocalDateTime dataInicio;

    @Column(nullable = false, name = "data_fim")
    private LocalDateTime dataFim;

    @Column(precision = 5, scale = 2, name = "percentual_desconto")
    private BigDecimal percentualDesconto;

    @Column(precision = 12, scale = 2, name = "valor_desconto")
    private BigDecimal valorDesconto;

    @Column(precision = 12, scale = 2, name = "valor_minimo_carrinho")
    private BigDecimal valorMinimoCarrinho;

    @Column(nullable = false)
    private boolean ativa;

    // Opções do protótipo (promocao-nova): encerrar ao esgotar, Ofertas, selo e destaque na capa
    @Column(nullable = false, name = "encerrar_sem_estoque", columnDefinition = "boolean default false")
    private boolean encerrarSemEstoque;

    @Column(nullable = false, name = "exibir_em_ofertas", columnDefinition = "boolean default true")
    private boolean exibirEmOfertas = true;

    @Column(nullable = false, name = "selo_oferta", columnDefinition = "boolean default true")
    private boolean seloOferta = true;

    @Column(nullable = false, name = "destaque_home", columnDefinition = "boolean default false")
    private boolean destaqueHome;

    @ManyToMany
    @JoinTable(name = "promocao_produto",
            joinColumns = @JoinColumn(name = "id_promocao"),
            inverseJoinColumns = @JoinColumn(name = "id_produto"))
    private List<Produto> produtos = new ArrayList<>();

    @OneToMany(mappedBy = "promocao")
    private List<DescontoPedido> descontos = new ArrayList<>();

    /** Encerrada por falta de estoque: a opção ligada e nenhum produto da promoção disponível. */
    public boolean esgotada() {
        return encerrarSemEstoque && !produtos.isEmpty()
                && produtos.stream().allMatch(p -> br.com.droneshop.catalogo.service.KitCalculo.disponivel(p) <= 0);
    }

    public boolean isEncerrarSemEstoque() { return encerrarSemEstoque; }
    public void setEncerrarSemEstoque(boolean v) { this.encerrarSemEstoque = v; }
    public boolean isExibirEmOfertas() { return exibirEmOfertas; }
    public void setExibirEmOfertas(boolean v) { this.exibirEmOfertas = v; }
    public boolean isSeloOferta() { return seloOferta; }
    public void setSeloOferta(boolean v) { this.seloOferta = v; }
    public boolean isDestaqueHome() { return destaqueHome; }
    public void setDestaqueHome(boolean v) { this.destaqueHome = v; }

    public String getNome() {
        return nome;
    }

    public void setNome(String nome) {
        this.nome = nome;
    }

    public EscopoPromocao getEscopo() {
        return escopo;
    }

    public void setEscopo(EscopoPromocao escopo) {
        this.escopo = escopo;
    }

    public LocalDateTime getDataInicio() {
        return dataInicio;
    }

    public void setDataInicio(LocalDateTime dataInicio) {
        this.dataInicio = dataInicio;
    }

    public LocalDateTime getDataFim() {
        return dataFim;
    }

    public void setDataFim(LocalDateTime dataFim) {
        this.dataFim = dataFim;
    }

    public BigDecimal getPercentualDesconto() {
        return percentualDesconto;
    }

    public void setPercentualDesconto(BigDecimal percentualDesconto) {
        this.percentualDesconto = percentualDesconto;
    }

    public BigDecimal getValorDesconto() {
        return valorDesconto;
    }

    public void setValorDesconto(BigDecimal valorDesconto) {
        this.valorDesconto = valorDesconto;
    }

    public BigDecimal getValorMinimoCarrinho() {
        return valorMinimoCarrinho;
    }

    public void setValorMinimoCarrinho(BigDecimal valorMinimoCarrinho) {
        this.valorMinimoCarrinho = valorMinimoCarrinho;
    }

    public boolean isAtiva() {
        return ativa;
    }

    public void setAtiva(boolean ativa) {
        this.ativa = ativa;
    }

    public List<Produto> getProdutos() {
        return produtos;
    }

    public void setProdutos(List<Produto> produtos) {
        this.produtos = produtos;
    }

    public List<DescontoPedido> getDescontos() {
        return descontos;
    }
}
