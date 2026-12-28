package com.example.demo1;

import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.ChoiceBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.TextArea;
import javafx.scene.layout.GridPane;
import javafx.scene.text.Text;
import javafx.stage.Stage;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.IOException;
import java.sql.SQLException;
import java.util.Map;

public class HelloController2 {


    @FXML
    private GridPane gp1;
    @FXML
    private GridPane gp11;
    @FXML
    private GridPane gp111;
    @FXML
    private GridPane gpStrateg;
    @FXML
    private Text liga;
    @FXML
    void initialize() throws SQLException, IOException {
    StaticsBase sb = new StaticsBase();
    String liga_t = getOperation();
        sb.startR1(gp1,liga_t);
        sb.startR2(gp11,liga_t);
        sb.startR3(gp111);
        sb.stratTable(gpStrateg, liga_t);
        liga.setText(liga_t);
    }
    String getOperation() throws IOException {


        File file = new File("C://temp//static.txt");

        BufferedReader br = new BufferedReader(new FileReader(file));

        String str1;
        String str2 = null;

        while (true)
        {
            if ((str1 = br.readLine()) == null) break;
            str2 = str1;
        }
        return str2;

    }

}