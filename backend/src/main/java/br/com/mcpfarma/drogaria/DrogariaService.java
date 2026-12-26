package br.com.mcpfarma.drogaria;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

@Service
class DrogariaService {

    private static final Pattern CNPJ = Pattern.compile("[A-Za-z0-9]{12}[0-9]{2}");
    private static final Pattern CNPJ_COM_MASCARA =
            Pattern.compile("[A-Za-z0-9]{2}\\.[A-Za-z0-9]{3}\\.[A-Za-z0-9]{3}/[A-Za-z0-9]{4}-[0-9]{2}");
    private static final Pattern CNPJ_NUMERICO_REPETIDO = Pattern.compile("([0-9])\\1{13}");
    private static final Pattern CEP = Pattern.compile("[0-9]{5}-?[0-9]{3}");
    private static final Pattern TELEFONE_INFORMADO = Pattern.compile("[+]?[0-9() .-]+");
    private static final Pattern TELEFONE_INTERNACIONAL = Pattern.compile("[+][1-9][0-9]{7,14}");
    private static final Pattern TELEFONE_BRASILEIRO = Pattern.compile("[1-9][0-9]{9,10}");
    private static final Pattern HORA = Pattern.compile("(?:[01][0-9]|2[0-3]):[0-5][0-9]");
    private static final Set<String> UFS = Set.of(
            "AC", "AL", "AP", "AM", "BA", "CE", "DF", "ES", "GO",
            "MA", "MT", "MS", "MG", "PA", "PB", "PR", "PE", "PI",
            "RJ", "RN", "RS", "RO", "RR", "SC", "SP", "SE", "TO");
    private static final List<String> DIAS =
            List.of("SEGUNDA", "TERCA", "QUARTA", "QUINTA", "SEXTA", "SABADO", "DOMINGO");
    private static final Set<String> FUSOS = Set.copyOf(ZoneId.getAvailableZoneIds());

    private final DrogariaRepository repository;

    DrogariaService(DrogariaRepository repository) {
        this.repository = repository;
    }

    @Transactional(readOnly = true)
    public Optional<Drogaria> buscar() {
        return repository.buscar();
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Resultado salvar(DrogariaEntradaDTO entrada) {
        var cadastro = new Drogaria.Cadastro(
                texto(entrada.razaoSocial(), "razaoSocial"), texto(entrada.nomeFantasia(), "nomeFantasia"),
                cnpj(entrada.cnpj()), texto(entrada.logradouro(), "logradouro"), texto(entrada.numero(), "numero"),
                complemento(entrada.complemento()), texto(entrada.bairro(), "bairro"),
                texto(entrada.municipio(), "municipio"), uf(entrada.uf()), cep(entrada.cep()),
                telefone(entrada.telefone(), "telefone"), whatsapp(entrada.whatsapp()),
                texto(entrada.email(), "email"), horario(entrada.horarioFuncionamento()), fuso(entrada.fusoHorario()));

        // Após um conflito, o UPDATE lê a versão confirmada pela transação concorrente.
        return repository.inserir(cadastro)
                .map(drogaria -> new Resultado(drogaria, true))
                .orElseGet(() -> new Resultado(repository.atualizar(cadastro), false));
    }

    private static String texto(String valor, String campo) {
        String normalizado = valor.strip();
        if (normalizado.isEmpty() || normalizado.indexOf(0) >= 0) {
            throw new CampoInvalido(campo);
        }
        return normalizado;
    }

    private static String complemento(String valor) {
        return valor == null || valor.isBlank() ? null : texto(valor, "complemento");
    }

    private static String cnpj(String valor) {
        String normalizado = valor.strip();
        if (CNPJ_COM_MASCARA.matcher(normalizado).matches()) {
            normalizado = normalizado.replaceAll("[./-]", "");
        }
        if (!CNPJ.matcher(normalizado).matches() || CNPJ_NUMERICO_REPETIDO.matcher(normalizado).matches()) {
            throw new CampoInvalido("cnpj");
        }
        normalizado = normalizado.toUpperCase(Locale.ROOT);
        if (digitoCnpj(normalizado, 12) != normalizado.charAt(12) - '0'
                || digitoCnpj(normalizado, 13) != normalizado.charAt(13) - '0') {
            throw new CampoInvalido("cnpj");
        }
        return normalizado;
    }

    private static int digitoCnpj(String cnpj, int tamanho) {
        int soma = 0;
        for (int posicao = 0; posicao < tamanho; posicao++) {
            int peso = 2 + (tamanho - 1 - posicao) % 8;
            soma += (cnpj.charAt(posicao) - '0') * peso;
        }
        int resto = soma % 11;
        return resto < 2 ? 0 : 11 - resto;
    }

    private static String uf(String valor) {
        String normalizado = valor.strip().toUpperCase(Locale.ROOT);
        if (!UFS.contains(normalizado)) {
            throw new CampoInvalido("uf");
        }
        return normalizado;
    }

    private static String cep(String valor) {
        String normalizado = valor.strip();
        if (!CEP.matcher(normalizado).matches()) {
            throw new CampoInvalido("cep");
        }
        return normalizado.replace("-", "");
    }

    private static String telefone(String valor, String campo) {
        String normalizado = valor.strip();
        if (!TELEFONE_INFORMADO.matcher(normalizado).matches()) {
            throw new CampoInvalido(campo);
        }

        normalizado = normalizado.replaceAll("[() .-]", "");
        if (TELEFONE_BRASILEIRO.matcher(normalizado).matches()) {
            normalizado = "+55" + normalizado;
        }
        if (!TELEFONE_INTERNACIONAL.matcher(normalizado).matches()) {
            throw new CampoInvalido(campo);
        }
        return normalizado;
    }

    private static String whatsapp(String valor) {
        return valor == null || valor.isBlank() ? null : telefone(valor, "whatsapp");
    }

    private static String fuso(String valor) {
        String normalizado = valor.strip();
        if (!FUSOS.contains(normalizado)) {
            throw new CampoInvalido("fusoHorario");
        }
        return normalizado;
    }

    private static Map<String, List<Drogaria.Intervalo>> horario(Map<String, List<Drogaria.Intervalo>> informado) {
        if (!informado.keySet().equals(Set.copyOf(DIAS))) {
            throw new CampoInvalido("horarioFuncionamento");
        }
        Map<String, List<Drogaria.Intervalo>> normalizado = new LinkedHashMap<>();
        for (String dia : DIAS) {
            normalizado.put(dia, intervalos(informado.get(dia), "horarioFuncionamento." + dia));
        }
        return normalizado;
    }

    private static List<Drogaria.Intervalo> intervalos(List<Drogaria.Intervalo> informados, String campo) {
        if (informados == null) {
            throw new CampoInvalido(campo);
        }
        var ordenados = new ArrayList<Drogaria.Intervalo>(informados.size());
        for (Drogaria.Intervalo intervalo : informados) {
            if (intervalo == null || intervalo.inicio() == null || intervalo.fim() == null
                    || !HORA.matcher(intervalo.inicio()).matches()
                    || !("24:00".equals(intervalo.fim()) || HORA.matcher(intervalo.fim()).matches())
                    || intervalo.inicio().compareTo(intervalo.fim()) >= 0) {
                throw new CampoInvalido(campo);
            }
            ordenados.add(intervalo);
        }
        ordenados.sort(Comparator.comparing(Drogaria.Intervalo::inicio));
        for (int indice = 1; indice < ordenados.size(); indice++) {
            if (ordenados.get(indice).inicio().compareTo(ordenados.get(indice - 1).fim()) < 0) {
                throw new CampoInvalido(campo);
            }
        }
        return List.copyOf(ordenados);
    }

    record Resultado(Drogaria drogaria, boolean criado) {
    }

    static final class CampoInvalido extends RuntimeException {

        private final String campo;

        CampoInvalido(String campo) {
            this.campo = campo;
        }

        String campo() {
            return campo;
        }
    }
}
