package br.com.droneshop.catalogo.service;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import br.com.droneshop.catalogo.model.Acessorio;
import br.com.droneshop.catalogo.model.Drone;
import br.com.droneshop.catalogo.model.Produto;

/**
 * Faixas dos filtros e selos dos cards da loja, como no protótipo (drones.html, acessorios.html).
 * As chaves das faixas são as que a URL da listagem usa (?alcance=5-10&autonomia=35+&anac=livre).
 */
final class Vitrine {

    record Faixa(String valor, String nome) {
    }

    static final List<Faixa> ALCANCES = List.of(new Faixa("ate-5", "Até 5 km"), new Faixa("5-10", "5 a 10 km"),
            new Faixa("10-15", "10 a 15 km"), new Faixa("15+", "Acima de 15 km"));
    static final List<Faixa> AUTONOMIAS = List.of(new Faixa("ate-20", "Até 20 min"),
            new Faixa("20-35", "20 a 35 min"), new Faixa("35+", "Acima de 35 min"));
    static final List<Faixa> ANAC = List.of(new Faixa("livre", "Até 250 g, sem registro"),
            new Faixa("sisant", "Exige SISANT"));
    static final List<Faixa> DISPONIBILIDADE = List.of(new Faixa("pronta", "Pronta entrega"),
            new Faixa("prevenda", "Pré-venda"));

    /** Selos técnicos vêm das tags do produto, na ordem desta lista. */
    private static final List<String> SELOS_TECNICOS = List.of("RTK", "FPV", "AGRO");
    static final int DIAS_NOVO = 90;

    private Vitrine() {
    }

    static String faixaAlcance(Produto p) {
        if (!(p instanceof Drone d) || d.getAlcanceMetros() == null)
            return null;
        int m = d.getAlcanceMetros();
        return m <= 5000 ? "ate-5" : m <= 10000 ? "5-10" : m <= 15000 ? "10-15" : "15+";
    }

    static String faixaAutonomia(Produto p) {
        if (!(p instanceof Drone d) || d.getAutonomiaMinutos() == null)
            return null;
        int m = d.getAutonomiaMinutos();
        return m <= 20 ? "ate-20" : m <= 35 ? "20-35" : "35+";
    }

    /** Registro ANAC/SISANT: o drone que não exige registro é o "até 250 g". */
    static String anac(Produto p) {
        if (!(p instanceof Drone d))
            return null;
        return d.isExigeRegistroAnac() ? "sisant" : "livre";
    }

    /** O acessório é compatível com o drone (slug do produto) ou com alguma versão do grupo (slug do grupo). */
    static boolean compativelCom(Produto p, String slug) {
        return p instanceof Acessorio a && a.getCompativeis().stream().anyMatch(c -> slug.equals(c.getSlug())
                || (c.getGrupo() != null && slug.equals(c.getGrupo().getSlug())));
    }

    static String seloTecnico(Produto p) {
        if (p.getTags() == null)
            return null;
        List<String> tags = Arrays.stream(p.getTags().split(",")).map(t -> t.trim().toUpperCase(Locale.ROOT)).toList();
        return SELOS_TECNICOS.stream().filter(tags::contains).findFirst().orElse(null);
    }

    static boolean novo(Produto p, LocalDate hoje) {
        LocalDate l = p.getDataLancamento();
        return l != null && !l.isAfter(hoje) && l.isAfter(hoje.minusDays(DIAS_NOVO));
    }
}
