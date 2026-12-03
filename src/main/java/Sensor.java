import java.util.Random;

// Sensor simulado. Cada valor parte da coleta anterior do mesmo ponto, puxado de volta para o
// valor tipico, com uma variacao pequena (curva normal). Um evento raro (chuva forte) pode
// elevar o valor: hoje so a turbidez usa isso.
public class Sensor {
    private static final double PESO_ANTERIOR = 0.3; // quanto da diferenca anterior permanece

    private final String tipo;
    private final String unidade;
    private final double valorMinimo;
    private final double valorMaximo;
    private final double valorTipico;
    private final double desvio;
    private final double chanceEvento;
    private final double aumentoMinimoEvento;
    private final double aumentoMaximoEvento;
    private final Random gerador = new Random();

    private Sensor(String tipo, String unidade, double valorMinimo, double valorMaximo,
                   double valorTipico, double desvio,
                   double chanceEvento, double aumentoMinimoEvento, double aumentoMaximoEvento) {
        this.tipo = tipo;
        this.unidade = unidade;
        this.valorMinimo = valorMinimo;
        this.valorMaximo = valorMaximo;
        this.valorTipico = valorTipico;
        this.desvio = desvio;
        this.chanceEvento = chanceEvento;
        this.aumentoMinimoEvento = aumentoMinimoEvento;
        this.aumentoMaximoEvento = aumentoMaximoEvento;
    }

    // Os tres sensores do projeto, usados pelo painel e pelo terminal.
    public static Sensor ph() {
        return new Sensor("pH", "pH", 6.0, 9.0, 7.2, 0.2, 0.0, 0.0, 0.0);
    }

    public static Sensor turbidez() {
        return new Sensor("Turbidez", "NTU", 0.5, 50.0, 3.0, 1.0, 0.10, 10.0, 45.0);
    }

    public static Sensor temperatura() {
        return new Sensor("Temperatura", "C", 20.0, 35.0, 25.0, 1.2, 0.0, 0.0, 0.0);
    }

    // Primeira coleta do ponto: parte do valor tipico.
    public Medicao coletar() {
        return coletar(valorTipico);
    }

    public Medicao coletar(double valorAnterior) {
        double valor = valorTipico + PESO_ANTERIOR * (valorAnterior - valorTipico)
                + gerador.nextGaussian() * desvio;
        if (gerador.nextDouble() < chanceEvento) {
            valor += aumentoMinimoEvento
                    + gerador.nextDouble() * (aumentoMaximoEvento - aumentoMinimoEvento);
        }
        return new Medicao(tipo, Math.max(valorMinimo, Math.min(valorMaximo, valor)), unidade);
    }
}
