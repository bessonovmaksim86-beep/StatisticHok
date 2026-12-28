package com.example.demo1;


import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.fxml.FXML;
import javafx.scene.chart.CategoryAxis;
import javafx.scene.chart.LineChart;
import javafx.scene.chart.NumberAxis;
import javafx.scene.chart.XYChart;
import javafx.scene.control.Button;
import javafx.scene.control.ChoiceBox;
import javafx.scene.control.RadioButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.text.Text;

import java.sql.Date;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;



public class ControllerGraphicEff {
    LocalDate l_date = LocalDate.now();

    public static boolean counter_this_month = false;
    public static boolean counter_month = false;
    public static boolean counter_this_year = false;
    final CategoryAxis xAxis = new CategoryAxis();
    final NumberAxis yAxis = new NumberAxis();

    String[] months = {"январь", "февраль", "март", "апрель", "май", "июнь",
            "июль", "август", "сентябрь", "октябрь", "ноябрь", "декабрь"};
    Date date = null;
    int days = 0;
    String month = "";
    String str_year = "";

   /* Map<>EffForGraphic3*/


    @FXML
    private Button enter1;

    @FXML
    private LineChart<String, Double> ert;

    @FXML
    private ToggleGroup group1;

    @FXML
    private ToggleGroup group2;

    @FXML
    private Button info;

    @FXML
    private Text mess;

    @FXML
    private RadioButton month_and_year;

    @FXML
    private ChoiceBox<?> mouth;

    @FXML
    private RadioButton s_cust;

    @FXML
    private RadioButton s_pp;

    @FXML
    private RadioButton s_sb;

    @FXML
    private RadioButton s_test;

    @FXML
    private RadioButton this_mounth;

    @FXML
    private RadioButton this_year;

    @FXML
    private ChoiceBox<?> year;

    @FXML
    void initialize() {

        year.setVisible(false);mouth.setVisible(false);month_and_year.setVisible(false);
        enter1.setOnAction(event -> {



        });
    }
 /*   private ObservableList<XYChart.Series<Date, Double>> getChartDataYear(List<EffForGraphic3> list_final) {
        double aValue = 0;
        ObservableList<XYChart.Series<String, Double>> answer = FXCollections
                .observableArrayList();

        for (int i = 0; i < list_final.size(); i++) {
            XYChart.Series<String, Double> aSeries = new XYChart.Series<String, Double>();
            aSeries.setName(list_final.get(i).oper());
            for (int k = 0; k < list_final.get(i).map().size(); k++) {
                aSeries.getData().add(new XYChart.Data(months[k], aValue));
                aValue = list_final.get(i).map().get(k).doubleValue();
            }answer.add(aSeries);
        }
        return answer;
    }*/
   /* private ObservableList<XYChart.Series<String, Double>> getChartData(int days, List<EffForGraphic> list_final) {
        double aValue = 0;
        ObservableList<XYChart.Series<String, Double>> answer = FXCollections
                .observableArrayList();
        xAxis.setLabel("Даты месяца");
        yAxis.setLabel("ROI");
        for(int i = 0; i < list_final.size(); i++) {
            XYChart.Series<String, Double> aSeries = new XYChart.Series<String, Double>();
            aSeries.setName(list_final.get(i).oper());
            for (int k = 1; k <= days; k++) {
                String ch = Integer.toString(k);
                if(!list_final.get(i).map().containsKey(k)) {
                    ch = ch + "(вых)";
                    aSeries.getData().add(new XYChart.Data(ch, 0));
                } else {
                    aSeries.getData().add(new XYChart.Data(ch, aValue));

                    aValue = list_final.get(i).map().get(k).efficiency();}

            } answer.add(aSeries);
        }
        return answer;
    }
    private ObservableList<XYChart.Series<String, Double>> getChartDataYear(List<EffForGraphic3> list_final) {
        double aValue = 0;
        ObservableList<XYChart.Series<String, Double>> answer = FXCollections
                .observableArrayList();

        for (int i = 0; i < list_final.size(); i++) {
            XYChart.Series<String, Double> aSeries = new XYChart.Series<String, Double>();
            aSeries.setName(list_final.get(i).oper());
            for (int k = 0; k < list_final.get(i).map().size(); k++) {
                aSeries.getData().add(new XYChart.Data(months[k], aValue));
                aValue = list_final.get(i).map().get(k).doubleValue();
            }answer.add(aSeries);
        }
        return answer;
    }
    private void getMounthEff(){
        date = Date.valueOf(l_date.getYear() + "-" + l_date.getMonth().getValue() + "-01");
        days =  l_date.lengthOfMonth();
        month = "Загрузка на " + months[date.getMonth()] + "  " + l_date.getYear() + " года";
        if(!counter_this_month)
        {apdo.getEfficinencyDate(date, days, 2);
            apdo.allEfficiency(0);
            counter_this_month = true;}
        efficiency.putAll(((AnaliticsPDO) apdo).efficiency_for_graphics);
        all_efficiency.putAll(((AnaliticsPDO) apdo).all_efficiency);

        Map<Integer, Asd1> map1 = new HashMap<>(days);
        Map<Integer, Asd1> map2 = new HashMap<>(days);
        Map<Integer, Asd1> map3 = new HashMap<>(days);
        Map<Integer, Asd1> map4 = new HashMap<>(days);
        Map<Integer, Asd1> map5 = new HashMap<>(days);
        Map<Integer, Asd1> map6 = new HashMap<>(days);
        Map<Integer, Asd1> map7 = new HashMap<>(days);
        Map<Integer, Asd1> map8 = new HashMap<>(days);

        for (Map.Entry<Integer, Asd> eff : efficiency.entrySet()){
            map1.put(eff.getKey(), new Asd1(eff.getValue().date(),eff.getValue().effMWN().body_engraving()/a1*100));
            map2.put(eff.getKey(), new Asd1(eff.getValue().date(),eff.getValue().effMWN().barbell_welding()/b1*100));
            map3.put(eff.getKey(), new Asd1(eff.getValue().date(),
                    (eff.getValue().effMWN().cable_iwworfacis() + eff.getValue().effMWN().tube_heat_shrink() +  eff.getValue().effMWN().tube_rolling())/abc*100));
            map4.put(eff.getKey(), new Asd1(eff.getValue().date(),
                    (eff.getValue().effMWN().cable_installation() + eff.getValue().effMWN().kernel_rt() +  eff.getValue().effMWN().kernel_rufs() + eff.getValue().effMWN().assembling())/e_k*100));
            map5.put(eff.getKey(), new Asd1(eff.getValue().date(),
                    (eff.getValue().effMWN().customization())/abc1*100));
            map6.put(eff.getKey(), new Asd1(eff.getValue().date(),
                    (eff.getValue().effMWN().climate_testing())/e_k1*100));
            map7.put(eff.getKey(), new Asd1(eff.getValue().date(),
                    ( eff.getValue().effMWN().psi())/e_k2*100));
            map8.put(eff.getKey(), new Asd1(eff.getValue().date(),
                    ( eff.getValue().effMWN().cable_motc())/e_k3*100));


        }// сборка
        EffForGraphic efg1 = new EffForGraphic(NAME_GRAV_KORPUS, map1);
        EffForGraphic efg2 = new EffForGraphic(NAME_SBORKA_SHTANGA, map2);
        EffForGraphic efg3 = new EffForGraphic(NAME_TERM_TRUBKA + "\n" + NAME_SBORKA_TRUBKA  + "\n" + NAME_OTREZKA_CABEL, map3);
        EffForGraphic efg4 = new EffForGraphic(NAME_SBORKA_CABEL + "\n" + NAME_OTREZKA_STERGEN  + "\n" + NAME_NAREZKA_STERGEN  + "\n" + NAME_SBORKA, map4);
        EffForGraphic efg5 = new EffForGraphic(NAME_CUSTOMIZATION, map5);
        EffForGraphic efg6 = new EffForGraphic(NAME_CLIMATE_TESTING, map6);
        EffForGraphic efg7 = new EffForGraphic( NAME_PSI, map7);
        EffForGraphic efg8 = new EffForGraphic( MANUFACTURE_OF_THERMAL_CABLES, map8);

        list_of_mounth.add(efg1);
        list_of_mounth.add(efg2);
        list_of_mounth.add(efg3);
        list_of_mounth.add(efg4);
        list_of_mounth.add(efg5);
        list_of_mounth.add(efg6);
        list_of_mounth.add(efg7);
        list_of_mounth.add(efg8);
    }
    private void getYearEff() {
        date = Date.valueOf(l_date.getYear() + "-" + "01-01");
        days = l_date.lengthOfYear();
        month = "Загрузка на " + l_date.getYear() + " год";
        if (!counter_this_year) {
            apdo.getEfficinencyDate(date, days, 3);
            apdo.allEfficiency(0);
            counter_this_year = true;
        }


        efficiency.putAll(((AnaliticsPDO) apdo).efficiency_for_graphics);
        efficiency_for_graphics1.putAll(((AnaliticsPDO) apdo).efficiency_for_graphics1);
        all_efficiency.putAll(((AnaliticsPDO) apdo).all_efficiency);

        for (int i = 0; i < months.length; i++) {
            int y = 0;
            double recruitment = 0;
            double body_engraving = 0;
            double tube_heat_shrink = 0;
            double tube_rolling = 0;
            double tube_sealing_check = 0;
            double barbell_welding = 0;
            double barbell_sealing_check = 0;
            double cable_iwworfacis = 0;
            double cable_motc = 0;
            double cable_installation = 0;
            double kernel_rufs = 0;
            double kernel_rt = 0;
            double assembling = 0;
            double customization = 0;
            double climate_testing = 0;
            double psi = 0;
            double otk = 0;
            double registration_of_documents = 0;
            for (Map.Entry<Date, EfficiencyMassWithoutName> eff : efficiency_for_graphics1.entrySet()) {


                if (eff.getKey().getMonth() == i) {

                    recruitment = recruitment + eff.getValue().recruitment();
                    body_engraving = body_engraving + eff.getValue().body_engraving();
                    tube_heat_shrink = tube_heat_shrink + eff.getValue().tube_heat_shrink();
                    tube_rolling = tube_rolling + eff.getValue().tube_rolling();
                    tube_sealing_check = tube_sealing_check + eff.getValue().tube_sealing_check();
                    barbell_welding = barbell_welding + eff.getValue().barbell_welding();
                    barbell_sealing_check = barbell_sealing_check + eff.getValue().barbell_sealing_check();
                    cable_iwworfacis = cable_iwworfacis + eff.getValue().cable_iwworfacis();
                    cable_motc = cable_motc + eff.getValue().cable_motc();
                    cable_installation = cable_installation + eff.getValue().cable_installation();
                    kernel_rufs = kernel_rufs + eff.getValue().kernel_rufs();
                    kernel_rt = kernel_rt + eff.getValue().kernel_rt();
                    assembling = assembling + eff.getValue().assembling();
                    customization = customization + eff.getValue().customization();
                    climate_testing = climate_testing + eff.getValue().climate_testing();
                    psi = psi + eff.getValue().psi();
                    otk = otk + eff.getValue().otk();
                    registration_of_documents = registration_of_documents + eff.getValue().registration_of_documents();
                    y++;
                }
            }
            Asd3 asd3 = new Asd3(months[i], new EfficiencyMassWithoutName(
                    recruitment/y, body_engraving/y, tube_heat_shrink/y, tube_rolling/y,
                    tube_sealing_check/y, barbell_welding/y, barbell_sealing_check/y, cable_iwworfacis/y,
                    cable_motc/y,
                    cable_installation/y, kernel_rufs/y, kernel_rt/y, assembling/y, customization/y,
                    climate_testing/y, psi/y, otk/y, registration_of_documents/y));
            list1.add(asd3);
        }
        Map<Integer,Double> map_exe1 = new HashMap<>();
        Map<Integer,Double> map_exe2 = new HashMap<>();
        Map<Integer,Double> map_exe3 = new HashMap<>();
        Map<Integer,Double> map_exe4 = new HashMap<>();
        Map<Integer,Double> map_exe5 = new HashMap<>();
        Map<Integer,Double> map_exe6 = new HashMap<>();
        Map<Integer,Double> map_exe7 = new HashMap<>();
        Map<Integer,Double> map_exe8 = new HashMap<>();

        for (int i = 0; i <  list1.size(); i++){

            map_exe1.put(i, list1.get(i).effMWN().body_engraving()/a1*100);
            map_exe2.put(i, list1.get(i).effMWN().barbell_welding()/b1*100);
            map_exe3.put(i, (list1.get(i).effMWN().cable_iwworfacis() + list1.get(i).effMWN().tube_heat_shrink() + list1.get(i).effMWN().tube_rolling())/abc*100);
            map_exe4.put(i, (list1.get(i).effMWN().assembling() + list1.get(i).effMWN().cable_installation() + list1.get(i).effMWN().kernel_rt() + list1.get(i).effMWN().kernel_rufs())/e_k*100);
            map_exe5.put(i, list1.get(i).effMWN().customization()/abc1*100);
            map_exe6.put(i, list1.get(i).effMWN().climate_testing()/e_k1*100);
            map_exe7.put(i, list1.get(i).effMWN().psi()/e_k2*100);
            map_exe8.put(i, list1.get(i).effMWN().cable_motc()/e_k3*100);
        }
        EffForGraphic3 efg1 = new EffForGraphic3(NAME_GRAV_KORPUS, map_exe1);
        EffForGraphic3 efg2 = new EffForGraphic3(NAME_SBORKA_SHTANGA, map_exe2);
        EffForGraphic3 efg3 = new EffForGraphic3(NAME_TERM_TRUBKA + "\n" + NAME_SBORKA_TRUBKA  + "\n" + NAME_OTREZKA_CABEL, map_exe3);
        EffForGraphic3 efg4 = new EffForGraphic3(NAME_SBORKA_CABEL + "\n" + NAME_OTREZKA_STERGEN  + "\n" + NAME_NAREZKA_STERGEN  + "\n" + NAME_SBORKA, map_exe4);
        EffForGraphic3 efg5 = new EffForGraphic3(NAME_CUSTOMIZATION, map_exe5);
        EffForGraphic3 efg6 = new EffForGraphic3(NAME_CLIMATE_TESTING, map_exe6);
        EffForGraphic3 efg7 = new EffForGraphic3(NAME_PSI, map_exe7);
        EffForGraphic3 efg8 = new EffForGraphic3(MANUFACTURE_OF_THERMAL_CABLES, map_exe8);

        list_of_years.add(efg1);
        list_of_years.add(efg2);
        list_of_years.add(efg3);
        list_of_years.add(efg4);
        list_of_years.add(efg5);
        list_of_years.add(efg6);
        list_of_years.add(efg7);
        list_of_years.add(efg8);
    }*/
}