package main.java.com.aliprinsa.administracion.gusto.controller;

import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.scene.chart.BarChart;
import javafx.scene.chart.NumberAxis;
import javafx.scene.chart.PieChart;
import javafx.scene.chart.XYChart;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.util.StringConverter;
import main.java.com.aliprinsa.administracion.gusto.dto.response.DashboardDTOResponse;
import main.java.com.aliprinsa.administracion.gusto.service.DashboardService;
import main.java.com.aliprinsa.administracion.gusto.util.ManejadorErrores;

public class DashboardController {

    private final DashboardService dashboardService;

    @FXML private Label lblTotal;
    @FXML private Label lblOperativos;
    @FXML private Label lblGarantias;
    @FXML private Label lblSinAsignar;
    @FXML private Label lblComputadoras;
    @FXML private Label lblDispositivos;
    @FXML private Label lblTelefonos;
    @FXML private Label lblEstadoCarga;
    @FXML private Button btnActualizar;
    @FXML private PieChart chartEstados;
    @FXML private BarChart<String, Number> chartTipos;

    // public: la factory del SceneManager (otro paquete) lo invoca
    public DashboardController(DashboardService dashboardService) {
        this.dashboardService = dashboardService;
    }

    @FXML
    private void initialize() {
        // Equipos por tipo: las etiquetas del eje siempre son enteros (nunca 1.5 equipos)
        NumberAxis eje = (NumberAxis) chartTipos.getYAxis();
        eje.setTickLabelFormatter(new StringConverter<>() {
            @Override public String toString(Number n) { return String.valueOf(n.intValue()); }
            @Override public Number fromString(String s) { return Integer.valueOf(s); }
        });
        cargarDatos();
    }

    @FXML
    private void cargarDatos() {
        btnActualizar.setDisable(true);
        lblEstadoCarga.setText("Cargando...");

        Task<DashboardDTOResponse> tarea = new Task<>() {
            @Override
            protected DashboardDTOResponse call() throws Exception {
                return dashboardService.obtenerResumen();
            }
        };

        tarea.setOnSucceeded(e -> {
            mostrar(tarea.getValue());
            lblEstadoCarga.setText("");
            btnActualizar.setDisable(false);
        });

        tarea.setOnFailed(e -> {
            // Queda en gusto.log; en pantalla, el mensaje con su código de error
            lblEstadoCarga.setText(ManejadorErrores.mensajeParaUsuario(tarea.getException()));
            btnActualizar.setDisable(false);
        });

        Thread hilo = new Thread(tarea, "dashboard-loader");
        hilo.setDaemon(true);   // no impide cerrar la app
        hilo.start();
    }

    private void mostrar(DashboardDTOResponse d) {
        lblTotal.setText(String.valueOf(d.getTotalEquipos()));
        lblOperativos.setText(String.valueOf(d.getOperativos()));
        lblGarantias.setText(String.valueOf(d.getGarantiasPorVencer()));
        lblSinAsignar.setText(String.valueOf(d.getSinAsignar()));
        lblComputadoras.setText(String.valueOf(d.getTotalComputadoras()));
        lblDispositivos.setText(String.valueOf(d.getTotalDispositivos()));
        lblTelefonos.setText(String.valueOf(d.getTotalTelefonos()));

        chartEstados.getData().clear();
        d.getPorEstado().forEach((estado, cant) ->
                chartEstados.getData().add(new PieChart.Data(estado + " (" + cant + ")", cant)));

        XYChart.Series<String, Number> serie = new XYChart.Series<>();
        d.getPorTipo().forEach((tipo, cant) ->
                serie.getData().add(new XYChart.Data<>(tipo, cant)));
        chartTipos.getData().setAll(serie);
        ajustarEjeTipos(d);
    }

    /** Eje Y de 0 al máximo, con paso entero (1 si hay pocos equipos, mayor si hay muchos). */
    private void ajustarEjeTipos(DashboardDTOResponse d) {
        int max = d.getPorTipo().values().stream().mapToInt(Integer::intValue).max().orElse(0);
        int paso = Math.max(1, (int) Math.ceil(max / 5.0));
        int tope = Math.max(paso, ((max + paso - 1) / paso) * paso);   // múltiplo del paso >= max

        NumberAxis eje = (NumberAxis) chartTipos.getYAxis();
        eje.setAutoRanging(false);
        eje.setLowerBound(0);
        eje.setUpperBound(tope);
        eje.setTickUnit(paso);
    }
}