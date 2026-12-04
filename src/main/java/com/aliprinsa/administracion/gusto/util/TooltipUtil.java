package main.java.com.aliprinsa.administracion.gusto.util;

import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.Tooltip;
import javafx.scene.text.Text;


public final class TooltipUtil {

    private TooltipUtil() {}

        public static <T> void aplicarTooltipSiTruncado(TableColumn<T, String> columna) {
        // Si cambia el ancho de la columna (ej. al redimensionar la ventana),
        // forzamos a reevaluar todas las celdas de la tabla.
        columna.widthProperty().addListener((obs, anchoViejo, anchoNuevo) -> {
            if (columna.getTableView() != null) {
                columna.getTableView().refresh();
            }
        });

        columna.setCellFactory(col -> new TableCell<T, String>() {
            private final Tooltip tooltip = new Tooltip();

            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);

                if (empty || item == null) {
                    setText(null);
                    setTooltip(null);
                    return;
                }

                setText(item);
                applyCss(); // asegura que getFont() ya tenga la fuente real del CSS aplicado

                Text textoMedido = new Text(item);
                textoMedido.setFont(getFont());
                double anchoTexto = textoMedido.getLayoutBounds().getWidth();
                double anchoDisponible = getTableColumn().getWidth() - getInsets().getLeft() - getInsets().getRight();

                if (anchoTexto > anchoDisponible) {
                    tooltip.setText(item);
                    setTooltip(tooltip);
                } else {
                    setTooltip(null);
                }
            }
        });
       }
     }