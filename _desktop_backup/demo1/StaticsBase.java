package com.example.demo1;

import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.layout.GridPane;
import javafx.scene.paint.Color;
import javafx.scene.text.Text;


import java.io.*;
import java.sql.*;
import java.sql.Date;
import java.time.LocalDate;
import java.util.*;

import static com.example.demo1.Config.*;


public class StaticsBase implements StaticsAnalitics {
    public static final String Z = ",";
    Connection dbConnection;
    Map<Integer, Match> allmatches = new HashMap<>();
    Map<String, Static> static_comand = new HashMap<>();
    Map<Integer, Match> allmatches_from_base = new HashMap<>();
    Map<Integer, MatchWithStat> allmatches_from_base_with_stat = new HashMap<>();
    Map<String, Total> total_map = new HashMap<>();
    Set<String> set = new HashSet<>();
    Map<String, Static> statics_command = new HashMap<>();
    Map<Integer, Commands> trt = new HashMap<>();
    Map<Integer, String> map_matches = new HashMap<>();
    Map<Integer, Map<String, Total>> smt = new HashMap<>();

    List<String> metodlist = new ArrayList<>(List.of("Метод1","Метод2","Метод3","Метод4","Метод5","Метод6","Метод7"));
    List<String> stav = new ArrayList<>(List.of("ТБ(4,5)","ТМ(4,5)","ТБ(5,5)","ТМ(5,5)","ТБ(6,5)","ТМ(6,5)"));

    Map<String, BROI> map = new HashMap<>();
    Map<String, BROI1>  m_br = new HashMap<>();
    Map<String, BestROI1>  m_br1 = new HashMap<>();
    Map<String, BestROI1> mm = new HashMap<>();
    Map<String, BROI2> mm1 = new HashMap<>();
    int povtor = 0;
    double shg = 0.00;
    double seg = 0.00;
    BestROI1 br_сhange = null;

    void prognoz(String liga_now, GridPane gp) throws IOException, SQLException {
        int a = 0;
        int min = 50;int min_matches = 80;int min_ROI = 10;
        ResultSet res1 = searchLastMatch2(liga_now);
        if(searchLastMatch(liga_now)) {

            while (res1.next()) {
                dsdsds(res1.getString(4));
                dsdsds1(res1.getString(5));
                dsdsds2(res1.getString(7));
            }
        }

        if(m_br.isEmpty()){dsdsds("metods");}
        Map<Integer, String> m = new HashMap<>();
        int h = 0;

        for( Map<String, Total> s:smt.values()) {
            h++;Map<Integer,String> map1 = new HashMap<>();
            int count_t1b1 = 0;
            int count_t1b2 = 0;
            int count_t1b3 = 0;
            int count_t1b4 = 0;
            int count_t1m1 = 0;
            int count_t1m2 = 0;
            int count_t1m3 = 0;
            int count_t1m4 = 0;
            float t1b1 = 0.00f;
            float t1b2 = 0.00f;
            float t1b3 = 0.00f;
            float t1b4 = 0.00f;
            float t1m1 = 0.00f;
            float t1m2 = 0.00f;
            float t1m3 = 0.00f;
            float t1m4 = 0.00f;
            int count_t2b1 = 0;
            int count_t2b2 = 0;
            int count_t2b3 = 0;
            int count_t2b4 = 0;
            int count_t2m1 = 0;
            int count_t2m2 = 0;
            int count_t2m3 = 0;
            int count_t2m4 = 0;
            float t2b1 = 0.00f;
            float t2b2 = 0.00f;
            float t2b3 = 0.00f;
            float t2b4 = 0.00f;
            float t2m1 = 0.00f;
            float t2m2 = 0.00f;
            float t2m3 = 0.00f;
            float t2m4 = 0.00f;

            /*for (String metod : metodlist) {
                switch ((int)s.get(metod).t1()) {
                    case 1 -> {
                        if ((m_br.get(metod).tb115().win() + m_br.get(metod).tb115().back() + m_br.get(metod).tb115().lose()) >= min_matches) {
                            if ((m_br.get(metod).tb115().win() + m_br.get(metod).tb115().back()) * 100 /
                                    (m_br.get(metod).tb115().win() + m_br.get(metod).tb115().back() + m_br.get(metod).tb115().lose()) * 100 > min) {
                                t1b1 = t1b1 + (float) ((m_br.get(metod).tb115().win() + m_br.get(metod).tb115().back()) * 10000 /
                                        (m_br.get(metod).tb115().win() + m_br.get(metod).tb115().back() + m_br.get(metod).tb115().lose())) / 100;
                                count_t1b1++;
                            }
                        }
                    }
                    case 2 -> {
                        if ((m_br.get(metod).tb125().win() + m_br.get(metod).tb125().back() + m_br.get(metod).tb125().lose())  >= min_matches) {
                            if ((m_br.get(metod).tb125().win() + m_br.get(metod).tb125().back()) * 100 / (m_br.get(metod).tb125().win() + m_br.get(metod).tb125().back() + m_br.get(metod).tb125().lose()) * 100 > min) {
                                t1b2 = t1b2 + (float) ((m_br.get(metod).tb125().win() + m_br.get(metod).tb125().back()) * 10000 /
                                        (m_br.get(metod).tb125().win() + m_br.get(metod).tb125().back() + m_br.get(metod).tb125().lose())) / 100;
                                count_t1b2++;
                            }
                        }
                        if ((m_br.get(metod).tm125().win() + m_br.get(metod).tm125().back() + m_br.get(metod).tm125().lose())  >= min_matches) {
                            if ((m_br.get(metod).tm125().win() + m_br.get(metod).tm125().back()) * 100 / (m_br.get(metod).tm125().win() + m_br.get(metod).tm125().back() + m_br.get(metod).tm125().lose()) * 100 > min) {
                                t1m2 = t1m2 + (float) ((m_br.get(metod).tm125().win() + m_br.get(metod).tm125().back()) * 10000 /
                                        (m_br.get(metod).tm125().win() + m_br.get(metod).tm125().back() + m_br.get(metod).tm125().lose())) / 100;
                                count_t1m2++;
                            }
                        }
                    }
                    case 3 -> {
                        if ((m_br.get(metod).tb135().win() + m_br.get(metod).tb135().back() + m_br.get(metod).tb135().lose())  >= min_matches) {
                            if ((m_br.get(metod).tb135().win() + m_br.get(metod).tb135().back()) * 100 / (m_br.get(metod).tb135().win() + m_br.get(metod).tb135().back() + m_br.get(metod).tb135().lose()) * 100 > min) {
                                t1b3 = t1b3 + (float) ((m_br.get(metod).tb135().win() + m_br.get(metod).tb135().back()) * 10000 /
                                        (m_br.get(metod).tb135().win() + m_br.get(metod).tb135().back() + m_br.get(metod).tb135().lose())) / 100;
                                count_t1b3++;
                            }
                        }
                        if ((m_br.get(metod).tm135().win() + m_br.get(metod).tm135().back() + m_br.get(metod).tm135().lose())  >= min_matches) {
                            if ((m_br.get(metod).tm135().win() + m_br.get(metod).tm135().back()) * 100 / (m_br.get(metod).tm135().win() + m_br.get(metod).tm135().back() + m_br.get(metod).tm135().lose()) * 100 > min) {
                                t1m3 = t1m3 + (float) ((m_br.get(metod).tm135().win() + m_br.get(metod).tm135().back()) * 10000 /
                                        (m_br.get(metod).tm135().win() + m_br.get(metod).tm135().back() + m_br.get(metod).tm135().lose())) / 100;
                                count_t1m3++;
                            }
                        }
                    }
                    case 4 -> {
                        if ((m_br.get(metod).tb145().win() + m_br.get(metod).tb145().back() + m_br.get(metod).tb145().lose())  >= min_matches) {
                            if ((m_br.get(metod).tb145().win() + m_br.get(metod).tb145().back()) * 100 / (m_br.get(metod).tb145().win() + m_br.get(metod).tb145().back() + m_br.get(metod).tb145().lose()) * 100 > min) {
                                t1b4 = t1b4 + (float) ((m_br.get(metod).tb145().win() + m_br.get(metod).tb145().back()) * 10000 /
                                        (m_br.get(metod).tb145().win() + m_br.get(metod).tb145().back() + m_br.get(metod).tb145().lose())) / 100;
                                count_t1b4++;
                            }
                        }
                        if ((m_br.get(metod).tm145().win() + m_br.get(metod).tm145().back() + m_br.get(metod).tm145().lose())  >= min_matches) {
                            if ((m_br.get(metod).tm145().win() + m_br.get(metod).tm145().back()) * 100 / (m_br.get(metod).tm145().win() + m_br.get(metod).tm145().back() + m_br.get(metod).tm145().lose()) * 100 > min) {
                                t1m4 = t1m4 + (float) ((m_br.get(metod).tm145().win() + m_br.get(metod).tm145().back()) * 10000 /
                                        (m_br.get(metod).tm145().win() + m_br.get(metod).tm145().back() + m_br.get(metod).tm145().lose())) / 100;
                                count_t1m4++;
                            }
                        }
                    }
                }
                switch ((int)s.get(metod).t2()) {
                    case 1 -> {
                        if ((m_br.get(metod).tb215().win() + m_br.get(metod).tb215().back() + m_br.get(metod).tb215().lose())  >= min_matches) {
                            if ((m_br.get(metod).tb215().win() + m_br.get(metod).tb215().back()) * 100 / (m_br.get(metod).tb215().win() + m_br.get(metod).tb215().back() + m_br.get(metod).tb215().lose()) * 100 > min) {
                                t2b1 = t2b1 + (float) ((m_br.get(metod).tb215().win() + m_br.get(metod).tb215().back()) * 10000 /
                                        (m_br.get(metod).tb215().win() + m_br.get(metod).tb215().back() + m_br.get(metod).tb215().lose())) / 100;
                                count_t2b1++;
                            }
                        }
                    }
                    case 2 -> {
                        if ((m_br.get(metod).tb225().win() + m_br.get(metod).tb225().back() + m_br.get(metod).tb225().lose())  >= min_matches) {
                            if ((m_br.get(metod).tb225().win() + m_br.get(metod).tb225().back()) * 100 / (m_br.get(metod).tb225().win() + m_br.get(metod).tb225().back() + m_br.get(metod).tb225().lose()) * 100 > min) {
                                t2b2 = t2b2 + (float) ((m_br.get(metod).tb225().win() + m_br.get(metod).tb225().back()) * 10000 /
                                        (m_br.get(metod).tb225().win() + m_br.get(metod).tb225().back() + m_br.get(metod).tb225().lose())) / 100;
                                count_t2b2++;
                            }
                        }
                        if ((m_br.get(metod).tm225().win() + m_br.get(metod).tm225().back() + m_br.get(metod).tm225().lose())  >= min_matches) {
                            if ((m_br.get(metod).tm225().win() + m_br.get(metod).tm225().back()) * 100 / (m_br.get(metod).tm225().win() + m_br.get(metod).tm225().back() + m_br.get(metod).tm225().lose()) * 100 > min) {
                                t2m2 = t2m2 + (float) ((m_br.get(metod).tm225().win() + m_br.get(metod).tm225().back()) * 10000 /
                                        (m_br.get(metod).tm225().win() + m_br.get(metod).tm225().back() + m_br.get(metod).tm225().lose())) / 100;
                                count_t2m2++;
                            }
                        }
                    }
                    case 3 -> {
                        if ((m_br.get(metod).tb235().win() + m_br.get(metod).tb235().back() + m_br.get(metod).tb235().lose())  >= min_matches) {
                            if ((m_br.get(metod).tb235().win() + m_br.get(metod).tb235().back()) * 100 / (m_br.get(metod).tb235().win() + m_br.get(metod).tb235().back() + m_br.get(metod).tb235().lose()) * 100 > min) {
                                t2b3 = t2b3 + (float) ((m_br.get(metod).tb235().win() + m_br.get(metod).tb235().back()) * 10000 /
                                        (m_br.get(metod).tb235().win() + m_br.get(metod).tb235().back() + m_br.get(metod).tb235().lose())) / 100;
                                count_t2b3++;
                            }
                        }
                        if ((m_br.get(metod).tm235().win() + m_br.get(metod).tm235().back() + m_br.get(metod).tm235().lose())  >= min_matches) {
                            if ((m_br.get(metod).tm235().win() + m_br.get(metod).tm235().back()) * 100 / (m_br.get(metod).tm235().win() + m_br.get(metod).tm235().back() + m_br.get(metod).tm235().lose()) * 100 > min) {
                                t2m3 = t2m3 + (float) ((m_br.get(metod).tm235().win() + m_br.get(metod).tm235().back()) * 10000 /
                                        (m_br.get(metod).tm235().win() + m_br.get(metod).tm235().back() + m_br.get(metod).tm235().lose())) / 100;
                                count_t2m3++;
                            }
                        }
                    }
                    case 4 -> {
                        if ((m_br.get(metod).tb245().win() + m_br.get(metod).tb245().back() + m_br.get(metod).tb245().lose())  >= min_matches) {
                            if ((m_br.get(metod).tb245().win() + m_br.get(metod).tb245().back()) * 100 / (m_br.get(metod).tb245().win() + m_br.get(metod).tb245().back() + m_br.get(metod).tb245().lose()) * 100 > min) {
                                t2b4 = t2b4 + (float) ((m_br.get(metod).tb245().win() + m_br.get(metod).tb245().back()) * 10000 /
                                        (m_br.get(metod).tb245().win() + m_br.get(metod).tb245().back() + m_br.get(metod).tb245().lose())) / 100;
                                count_t2b4++;
                            }
                        }
                        if ((m_br.get(metod).tm245().win() + m_br.get(metod).tm245().back() + m_br.get(metod).tm245().lose())  >= min_matches) {
                            if ((m_br.get(metod).tm245().win() + m_br.get(metod).tm245().back()) * 100 / (m_br.get(metod).tm245().win() + m_br.get(metod).tm245().back() + m_br.get(metod).tm245().lose()) * 100 > min) {
                                t2m4 = t2m4 + (float) ((m_br.get(metod).tm245().win() + m_br.get(metod).tm245().back()) * 10000 /
                                        (m_br.get(metod).tm245().win() + m_br.get(metod).tm245().back() + m_br.get(metod).tm245().lose())) / 100;
                                count_t2m4++;
                            }
                        }
                    }
                }
                }*/int d = 1;
            for (String metod : metodlist) {


                switch ((int)s.get(metod).t1()) {
                    case 1 -> {
                        if (interCom(m_br.get(metod).tb115(),1)) {
                            map1.put(d++,textS(metod,1,1,true,m_br.get(metod).tb115()));}
                    }
                    case 2 -> {
                        if (interCom(m_br.get(metod).tb125(),1)) {
                            map1.put(d++,textS(metod,2,1,true,m_br.get(metod).tb125()));
                           }
                        if (interCom(m_br.get(metod).tm125(),1)) {
                            map1.put(d++,textS(metod,2,1,false,m_br.get(metod).tm125()));
                           }

                    }
                    case 3 -> {
                        if (interCom(m_br.get(metod).tb135(),1)) {
                            map1.put(d++,textS(metod,3,1,true,m_br.get(metod).tb135()));
                           }
                        if (interCom(m_br.get(metod).tm135(),1)) {
                            map1.put(d++,textS(metod,3,1,false,m_br.get(metod).tm135()));
                            }

                    }
                    case 4 -> {
                        if (interCom(m_br.get(metod).tb145(),1)) {
                            map1.put(d++,textS(metod,4,1,true,m_br.get(metod).tb145()));
                           }
                        if (interCom(m_br.get(metod).tm145(),1)) {
                            map1.put(d++,textS(metod,4,1,false,m_br.get(metod).tm145()));
                            }

                    }

                }
                switch ((int)s.get(metod).t2()) {
                    case 1 -> {
                        if (interCom(m_br.get(metod).tb215(),1)) {
                            map1.put(d++,textS(metod,1,2,true,m_br.get(metod).tb215()));
                          }
                    }
                    case 2 -> {
                        if (interCom(m_br.get(metod).tb215(),1)) {
                            map1.put(d++,textS(metod,2,2,true,m_br.get(metod).tb215()));
                            }
                        if (interCom(m_br.get(metod).tm225(),1)) {
                            map1.put(d++,textS(metod,2,2,false,m_br.get(metod).tm225()));
                            }

                    }
                    case 3 -> {
                        if (interCom(m_br.get(metod).tb235(),1)) {
                            map1.put(d++,textS(metod,3,2,true,m_br.get(metod).tb235()));
                           }
                        if (interCom(m_br.get(metod).tm235(),1)) {
                            map1.put(d++,textS(metod,3,2,false,m_br.get(metod).tm235()));
                           }

                    }
                    case 4 -> {
                        if (interCom(m_br.get(metod).tb245(),1)) {
                            map1.put(d++,textS(metod,4,2,true,m_br.get(metod).tb245()));
                           }
                        if (interCom(m_br.get(metod).tm245(),1)) {
                            map1.put(d++,textS(metod,4,2,false,m_br.get(metod).tm245()));
                            }

                    }

                }
                if (s.get(metod).t1() !=0 && s.get(metod).t2() !=0){
                    int frt = (int)(s.get(metod).t1() + s.get(metod).t2());
                    if (interCom(m_br.get(metod).tm45(),1)) {
                        map1.put(d++,"Расчётный тотал - " + frt +"." + " меньше 4,5 " + 100*m_br.get(metod).tm45().win()/(m_br.get(metod).tm45().win()+m_br.get(metod).tm45().lose()) + "%");}
                    if (interCom(m_br.get(metod).tm55(),1)) {
                        map1.put(d++,"Расчётный тотал - " + frt +"." + " меньше 5,5 " + 100*m_br.get(metod).tm55().win()/(m_br.get(metod).tm55().win()+m_br.get(metod).tm55().lose()) + "%");}
                    if (interCom(m_br.get(metod).tm65(),1)) {
                        map1.put(d++,"Расчётный тотал - " + frt +"." + " меньше 6,5 " + 100*m_br.get(metod).tm65().win()/(m_br.get(metod).tm65().win()+m_br.get(metod).tm65().lose()) + "%");}
                    if (interCom(m_br.get(metod).tb45(),1)) {
                        map1.put(d++,"Расчётный тотал - " + frt +"." + " больше 4,5 " + 100*m_br.get(metod).tb45().win()/(m_br.get(metod).tb45().win()+m_br.get(metod).tb45().lose()) + "%");}
                    if (interCom(m_br.get(metod).tb55(),1)) {
                        map1.put(d++,"Расчётный тотал - " + frt +"." + " больше 5,5 " + 100*m_br.get(metod).tb55().win()/(m_br.get(metod).tb55().win()+m_br.get(metod).tb55().lose()) + "%");}
                    if (interCom(m_br.get(metod).tb65(),1)) {
                        map1.put(d++,"Расчётный тотал - " + frt +"." + " больше 6,5 "+ 100*m_br.get(metod).tb65().win()/(m_br.get(metod).tb65().win()+m_br.get(metod).tb65().lose()) + "%");}

                    if(mm1.containsKey(metod)){
                            if(interCom(mm1.get(metod).tm45(),1)) {
                        map1.put(d++,"Расчётный тотал - " + frt +"." + " меньше 4,5 обратный " + 100*mm1.get(metod).tm45().win()/(mm1.get(metod).tm45().win()+mm1.get(metod).tm45().lose()) + "%");
                            if (interCom(mm1.get(metod).tm55(),1)) {
                        map1.put(d++,"Расчётный тотал - " + frt +"." + " меньше 5,5 обратный " + 100*mm1.get(metod).tm55().win()/(mm1.get(metod).tm55().win()+mm1.get(metod).tm55().lose()) + "%");}
                            if (interCom(mm1.get(metod).tm65(),1)) {
                        map1.put(d++,"Расчётный тотал - " + frt +"." + " меньше 6,5 обратный " + 100*mm1.get(metod).tm65().win()/(mm1.get(metod).tm65().win()+mm1.get(metod).tm65().lose()) + "%");}
                            if (interCom(mm1.get(metod).tb45(),1)) {
                        map1.put(d++,"Расчётный тотал - " + frt +"." + " больше 4,5 обратный " + 100*mm1.get(metod).tb45().win()/(mm1.get(metod).tb45().win()+mm1.get(metod).tb45().lose()) + "%");}
                            if (interCom(mm1.get(metod).tb55(),1)) {
                        map1.put(d++,"Расчётный тотал - " + frt +"." + " больше 5,5 обратный " + 100*mm1.get(metod).tb55().win()/(mm1.get(metod).tb55().win()+mm1.get(metod).tb55().lose()) + "%");}
                            if (interCom(mm1.get(metod).tm65(),1)) {
                        map1.put(d++,"Расчётный тотал - " + frt +"." + " больше 6,5 обратный "+ 100*mm1.get(metod).tb65().win()/(mm1.get(metod).tb65().win()+mm1.get(metod).tb65().lose()) + "%");}
                            }


                    }
                  /*  if (interCom1(m_br.get(metod).tm45().win(),m_br.get(metod).tm45().back(),m_br.get(metod).tm45().lose(), liga_now, metod, "ТМ(4,5)")) {
                        map1.put(d++," больше 4,5 " + 100*br_сhange.win()/(br_сhange.win()+br_сhange.lose()) + "%. Обратный!!!" );}
                    if (interCom1(m_br.get(metod).tm55().win(),m_br.get(metod).tm55().back(),m_br.get(metod).tm55().lose(), liga_now, metod, "ТМ(5,5)")) {
                        map1.put(d++," больше 5,5 " + 100*br_сhange.win()/(br_сhange.win()+br_сhange.lose()) + "%. Обратный!!!" );}
                    if (interCom1(m_br.get(metod).tm65().win(),m_br.get(metod).tm65().back(),m_br.get(metod).tm65().lose(), liga_now, metod, "ТМ(6,5)")) {
                        map1.put(d++," больше 6,5 " + 100*br_сhange.win()/(br_сhange.win()+br_сhange.lose()) + "%. Обратный!!!" );}
                    if (interCom1(m_br.get(metod).tb45().win(),m_br.get(metod).tb45().back(),m_br.get(metod).tb45().lose(), liga_now, metod, "ТБ(4,5)")) {
                        map1.put(d++," меньше 4,5 " + 100*br_сhange.win()/(br_сhange.win()+br_сhange.lose()) + "%. Обратный!!!" );}
                    if (interCom1(m_br.get(metod).tb55().win(),m_br.get(metod).tb55().back(),m_br.get(metod).tb55().lose(), liga_now, metod, "ТБ(5,5)")) {
                        map1.put(d++," меньше 5,5 " + 100*br_сhange.win()/(br_сhange.win()+br_сhange.lose()) + "%. Обратный!!!" );}
                    if (interCom1(m_br.get(metod).tb65().win(),m_br.get(metod).tb65().back(),m_br.get(metod).tb65().lose(), liga_now, metod, "ТБ(6,5)")) {
                        map1.put(d++," меньше 6,5 " + 100*br_сhange.win()/(br_сhange.win()+br_сhange.lose()) + "%. Обратный!!!" );}*/
                /*switch ((int)s.get(metod).t1() + (int)s.get(metod).t2()) {
                    case 2,3,4 -> {
                        if (interCom(m_br.get(metod).tm45().win(),m_br.get(metod).tm45().back(),m_br.get(metod).tm45().lose(),m_br.get(metod).tm45().ROI(),1)) {
                        map1.put(d++," меньше 4,5 " + metod + " " + m_br.get(metod).tm45().ROI());}
                        if (interCom(m_br.get(metod).tm55().win(),m_br.get(metod).tm55().back(),m_br.get(metod).tm55().lose(),m_br.get(metod).tm55().ROI(),1)) {
                        map1.put(d++," меньше 5,5 " + metod + " " + m_br.get(metod).tm55().ROI());}
                        if (interCom(m_br.get(metod).tm65().win(),m_br.get(metod).tm65().back(),m_br.get(metod).tm65().lose(),m_br.get(metod).tm65().ROI(),1)) {
                        map1.put(d++," меньше 6,5 " + metod + " " + m_br.get(metod).tm65().ROI());}
                        if (interCom(m_br.get(metod).tb45().win(),m_br.get(metod).tm45().back(),m_br.get(metod).tm45().lose(),m_br.get(metod).tm45().ROI(),-1)) {
                            map1.put(d++," больше 4,5 " + metod + " " + br_сhange.ROI() + " обратный ");}



                        if (interCom(m_br.get(metod).tm45().win(),m_br.get(metod).tm45().back(),m_br.get(metod).tm45().lose(),m_br.get(metod).tm45().ROI(),-1)) {
                            map1.put(d++," больше 4,5 " + metod + " " + br_сhange.ROI() + " обратный ");}
                        if (interCom(m_br.get(metod).tm55().win(),m_br.get(metod).tm55().back(),m_br.get(metod).tm55().lose(),m_br.get(metod).tm55().ROI(),-1)) {
                            map1.put(d++," больше 5,5 " + metod + " " + m_br.get(metod).tm55().ROI() + " обратный ");}
                        if (interCom(m_br.get(metod).tm65().win(),m_br.get(metod).tm65().back(),m_br.get(metod).tm65().lose(),m_br.get(metod).tm65().ROI(),-1)) {
                            map1.put(d," больше 6,5 " + metod + " " + m_br.get(metod).tm65().ROI() + " обратный ");}

                    }
                    case 5 -> {
                        if (interCom(m_br.get(metod).tb45().win(),m_br.get(metod).tb45().back(),m_br.get(metod).tb45().lose(),m_br.get(metod).tb45().ROI(),1)) {
                            map1.put(d++," больше 4,5 " + metod + " " + m_br.get(metod).tb45().ROI());}
                        if (interCom(m_br.get(metod).tm55().win(),m_br.get(metod).tm55().back(),m_br.get(metod).tm55().lose(),m_br.get(metod).tm55().ROI(),1)) {
                            map1.put(d++," меньше 5,5 " + metod + " " + m_br.get(metod).tm55().ROI());}
                        if (interCom(m_br.get(metod).tm65().win(),m_br.get(metod).tm65().back(),m_br.get(metod).tm65().lose(),m_br.get(metod).tm65().ROI(),1)) {
                            map1.put(d++," меньше 6,5 " + metod + " " + m_br.get(metod).tm65().ROI());}
                        if (interCom(m_br.get(metod).tb45().win(),m_br.get(metod).tb45().back(),m_br.get(metod).tb45().lose(),m_br.get(metod).tb45().ROI(),-2)) {
                            map1.put(d++," меньше 4,5 " + metod + " " + m_br.get(metod).tb45().ROI() + " обратный ");}
                        if (interCom(m_br.get(metod).tm55().win(),m_br.get(metod).tm55().back(),m_br.get(metod).tm55().lose(),m_br.get(metod).tm55().ROI(),-2)) {
                            map1.put(d++," больше 5,5 " + metod + " " + m_br.get(metod).tm55().ROI() + " обратный ");}
                        if (interCom(m_br.get(metod).tm65().win(),m_br.get(metod).tm65().back(),m_br.get(metod).tm65().lose(),m_br.get(metod).tm65().ROI(),-2)) {
                            map1.put(d," больше 6,5 " + metod + " " + m_br.get(metod).tm65().ROI() + " обратный ");}

                    }
                    case 6 -> {
                        if (interCom(m_br.get(metod).tb45().win(),m_br.get(metod).tb45().back(),m_br.get(metod).tb45().lose(),m_br.get(metod).tb45().ROI(),1)) {
                            map1.put(d++," больше 4,5 " + metod + " " + m_br.get(metod).tb45().ROI());}
                        if (interCom(m_br.get(metod).tb55().win(),m_br.get(metod).tb55().back(),m_br.get(metod).tb55().lose(),m_br.get(metod).tb55().ROI(),1)) {
                            map1.put(d++," больше 5,5 " + metod + " " + m_br.get(metod).tb55().ROI());}
                        if (interCom(m_br.get(metod).tm65().win(),m_br.get(metod).tm65().back(),m_br.get(metod).tm65().lose(),m_br.get(metod).tm65().ROI(),1)) {
                            map1.put(d++," меньше 6,5 " + metod + " " + m_br.get(metod).tm65().ROI());}
                        if (interCom(m_br.get(metod).tb45().win(),m_br.get(metod).tb45().back(),m_br.get(metod).tb45().lose(),m_br.get(metod).tb45().ROI(),-2)) {
                            map1.put(d++," меньше 4,5 " + metod + " " + m_br.get(metod).tb45().ROI() + " обратный ");}
                        if (interCom(m_br.get(metod).tb55().win(),m_br.get(metod).tb55().back(),m_br.get(metod).tb55().lose(),m_br.get(metod).tb55().ROI(),-2)) {
                            map1.put(d++," меньше 5,5 " + metod + " " + m_br.get(metod).tb55().ROI() + " обратный ");}
                        if (interCom(m_br.get(metod).tm65().win(),m_br.get(metod).tm65().back(),m_br.get(metod).tm65().lose(),m_br.get(metod).tm65().ROI(),-2)) {
                            map1.put(d," больше 6,5 " + metod + " " + m_br.get(metod).tm65().ROI() + " обратный ");}

                    }
                    case 7,8,9,10,11,12,13,14,15 -> {
                        if (interCom(m_br.get(metod).tb45().win(),m_br.get(metod).tb45().back(),m_br.get(metod).tb45().lose(),m_br.get(metod).tb45().ROI(),1)) {
                            map1.put(d++," больше 4,5 " + metod + " " + m_br.get(metod).tb45().ROI());}
                        if (interCom(m_br.get(metod).tb55().win(),m_br.get(metod).tb55().back(),m_br.get(metod).tb55().lose(),m_br.get(metod).tb55().ROI(),1)) {
                            map1.put(d++," больше 5,5 " + metod + " " + m_br.get(metod).tb55().ROI());}
                        if (interCom(m_br.get(metod).tb65().win(),m_br.get(metod).tb65().back(),m_br.get(metod).tb65().lose(),m_br.get(metod).tb65().ROI(),1)) {
                            map1.put(d++," больше 6,5 " + metod + " " + m_br.get(metod).tb65().ROI());}
                        if (interCom(m_br.get(metod).tb45().win(),m_br.get(metod).tb45().back(),m_br.get(metod).tb45().lose(),m_br.get(metod).tb45().ROI(),-2)) {
                            map1.put(d++," меньше 4,5 " + metod + " " + m_br.get(metod).tb45().ROI() + " обратный ");}
                        if (interCom(m_br.get(metod).tb55().win(),m_br.get(metod).tb55().back(),m_br.get(metod).tb55().lose(),m_br.get(metod).tb55().ROI(),-2)) {
                            map1.put(d++," меньше 5,5 " + metod + " " + m_br.get(metod).tb55().ROI() + " обратный ");}
                        if (interCom(m_br.get(metod).tb65().win(),m_br.get(metod).tb65().back(),m_br.get(metod).tb65().lose(),m_br.get(metod).tb65().ROI(),-2)) {
                            map1.put(d," меньше 6,5 " + metod + " " + m_br.get(metod).tb65().ROI() + " обратный ");}
                    }

                    }*/

                }

            } /*System.out.println(map1);*/
            m.put(h,fgsde(map1));
            /*int b1 = 0;int m1 = 0;int b2 = 0;int m2 = 0;
            float r1tb1 = 0.00f;float r1tb2 = 0.00f;float r1tb3 = 0.00f;float r1tb4 = 0.00f;
            float r1tm1 = 0.00f;float r1tm2 = 0.00f;float r1tm3 = 0.00f;float r1tm4 = 0.00f;
            float r2tb1 = 0.00f;float r2tb2 = 0.00f;float r2tb3 = 0.00f;float r2tb4 = 0.00f;
            float r2tm1 = 0.00f;float r2tm2 = 0.00f;float r2tm3 = 0.00f;float r2tm4 = 0.00f;
            if (count_t1b1 !=0){r1tb1=t1b1/count_t1b1;}  if (count_t1b2 !=0){r1tb2=t1b2/count_t1b2;} if (count_t1b3 !=0){r1tb3=t1b3/count_t1b3;}if (count_t1b4 !=0){r1tb4=t1b4/count_t1b4;}
            if (count_t1m1 !=0){r1tm1=t1m1/count_t1m1;}  if (count_t1m2 !=0){r1tm2=t1b2/count_t1m2;} if (count_t1m3 !=0){r1tm3=t1b3/count_t1m3;}if (count_t1b4 !=0){r1tm4=t1m4/count_t1m4;}
            if (count_t2b1 !=0){r2tb1=t2b1/count_t2b1;}  if (count_t2b2 !=0){r2tb2=t2b2/count_t2b2;} if (count_t2b3 !=0){r2tb3=t2b3/count_t2b3;}if (count_t2b4 !=0){r2tb4=t2b4/count_t2b4;}
            if (count_t2m1 !=0){r2tm1=t2m1/count_t2m1;}  if (count_t2m2 !=0){r2tm2=t2b2/count_t2m2;} if (count_t2m3 !=0){r2tm3=t2b3/count_t2m3;}if (count_t2b4 !=0){r2tm4=t2m4/count_t2m4;}
            if((r1tb1 + r2tb1)/2 > 80){b1 = 2; } if((r1tb2 + r2tb2)/2 > 70){b1 = 4; }if((r1tb3 + r2tb3)/2 > 60){b1 = 6; }if((r1tb4 + r2tb4)/2 > 55){b1 = 8;}
            if((r1tm1 + r2tm1)/2 > 55){m1 = 2; } if((r1tm2 + r2tm2)/2 > 60){m1 = 4; }if((r1tm3 + r2tm3)/2 > 70){m1 = 6; }if((r1tm4 + r2tm4)/2 > 80){m1 = 8;}
            if(r1tb1 > 80){b1 = 1;} if(r2tb1 > 80){b2 = 1;}
            if(r1tb2 > 80){b1 = 2;} if(r2tb2 > 80){b2 = 2;}
            if(r1tb3 > 80){b1 = 3;} if(r2tb3 > 80){b2 = 3;}
            if(r1tb4 > 80){b1 = 4;} if(r2tb4 > 80){b2 = 4;}
            if(r1tm4 > 80){m1 = 4;} if(r2tm4 > 80){m2 = 4;}
            if(r1tm3 > 80){m1 = 3;} if(r2tm3 > 80){m2 = 3;}
            if(r1tm2 > 80){m1 = 2;} if(r2tm2 > 80){m2 = 2;}
            if(r1tm1 > 80){m1 = 1;} if(r2tm1 > 80){m2 = 1;}
            System.out.println(h + " матч. Тотал команды 1 больше " + b1 + " и меньше " + m1 + ". Тотал команды 2 больше " + b2 + " и меньше " + m2);*/

        } /*System.out.println(m);*//*System.out.println(m.size());System.out.println(map_matches);System.out.println(m);*/
        for(int ss = 1;ss<=map_matches.size();ss++){

            System.out.println(map_matches.get(ss) + "\n" + m.get(ss));
        }
    }
    String textS(String met, int d, int c, boolean b, BestROI1 br){
    String s;
        if(b){s=" > ";}else {s=" < ";}
        return " ком" + c + " забъёт " + s + d + " " + met + " " + 100*br.win()/(br.win()+br.back()+br.lose()) + "%";
    }
    public String fgsde(Map<Integer,String> m){
        String it1 = "ИТ1";String it2 = "ИТ2";
        String total = "";
        String str = "";

        for (String s:m.values()){
            if(s.contains("ком1"))  {it1 = it1 + "\n" + s.substring(5, s.length()-1);}
            if(s.contains("ком2"))  {it2 = it2 + "\n" + s.substring(5, s.length()-1);}
            if(s.contains("больше") || s.contains("меньше"))  {total = total + "\n" + s;}
        }
        str = it1 + "\n" + it2 + "\n" + total;
        return str;
    }

    public boolean interCom(BestROI1 br, int a){
        int min = 5;int min_matches = 5;int min_ROI = a*1;
        boolean bb = false;
        if ((br.win() + br.back() + br.lose()) >= min_matches) {
            if(a < 0 ){
                if (br.ROI() * 100 / (br.win() + br.back() + br.lose()) < min_ROI && br.win() < br.lose())  {
                    bb = true;
                }
            }else {
                if (br.ROI() * 100 / (br.win() + br.back() + br.lose()) > min_ROI) { bb = true;}}}
        return bb;
    }
    public boolean interCom1(int w,int b,int l, String liga, String met, String st) throws SQLException {
        int min = 5;int min_matches = 5;

        boolean bb = false;
        if ((w + b + l) >= min_matches) {
            if ( w < l)  {
                br_сhange = changeStat(liga,met,st);
                if (br_сhange.ROI() > min){
                    bb = true;
                }else {br_сhange=null;}
            }
        }
        return bb;
    }

    public void stat(String liga_now) throws SQLException, IOException {
        ResultSet res1 = searchLastMatch2(liga_now);
        if(searchLastMatch(liga_now)){

            while (res1.next()){
                dsdsds(res1.getString(4));
                dsdsds1(res1.getString(5));
            }
        } else {
            System.out.println("Старт основного расчёта");
            if(res1.next()){
                System.out.println("Предыдущий расчёт счёта составил - " + Long.parseLong(res1.getString(6))/60000 + " минут");
            }else {
                System.out.println("Нет данных по расчёту времени");
            }

            System.out.println(liga_now);
            getAllMatchFromBaseWithSat(liga_now);

            long startTime = System.currentTimeMillis();
            String liga = liga_now;long endTime=0;
            for (String metod : metodlist) {
                System.out.println("Расчёт метода " + metod);
                raschStat(liga,metod);
                long endMet = System.currentTimeMillis();
                float time_min = (float) ((endMet - startTime)/60000);
                System.out.println(time_min);
            }
            endTime = System.currentTimeMillis();
            float time_min = (float) ((endTime - startTime)/60000);
            System.out.println("Основной расчёт методов составил " + time_min + " минут");
            System.out.println("Старт обратного расчёта");
            long startTime1 = System.currentTimeMillis();
            searchchangeStat(liga_now);
            long endTime1 = System.currentTimeMillis();
            float time_min1 = (float) ((endTime1 - startTime1)/60000);
            System.out.println("Обратный расчёт методов составил " + time_min1 + " минут");
            System.out.println("Общий расчёт методов составил " + (time_min1+time_min) + " минут");
            System.out.println("Запись В БД!");
            ResultSet res = searchLastMatch1(liga_now);
            Date d = null;
            while (res.next()){

                recNewCash(liga_now,res.getDate(1), res.getString(2), res.getString(3),
                        m_br.toString(), m_br1.toString(), String.valueOf(time_min1+time_min),mm.toString());}

        }

    }
    public void searchchangeStat(String liga) throws SQLException {
        for (String metod : metodlist){
            List<String> df = new ArrayList<>();
            if(m_br.get(metod).tb45().win() +2<m_br.get(metod).tb45().lose()){df.add(stav.get(0));}
            if(m_br.get(metod).tm45().win() +2<m_br.get(metod).tm45().lose()){df.add(stav.get(1));}
            if(m_br.get(metod).tb55().win() +2<m_br.get(metod).tb55().lose()){df.add(stav.get(2));}
            if(m_br.get(metod).tm55().win() +2<m_br.get(metod).tm55().lose()){df.add(stav.get(3));}
            if(m_br.get(metod).tb65().win() +2<m_br.get(metod).tb65().lose()){df.add(stav.get(4));}
            if(m_br.get(metod).tm65().win() +2<m_br.get(metod).tm65().lose()){df.add(stav.get(5));}
            changeStat1(liga,metod,df);
        }

    }
    public void raschStat(String liga,String metod) throws SQLException {
        getAllMatchFromBaseWithSat(liga);
        float roi_for_tb_1 = 1.14F;
        float roi_for_tb_2 = 1.40F;
        float roi_for_tb_3 = 2.05f;
        float roi_for_tb_4 = 4.00f;

        float roi_for_tm_1 = 4.00f;
        float roi_for_tm_2 = 2.05f;
        float roi_for_tm_3 = 1.40f;
        float roi_for_tm_4 = 1.14f;
        float tb_m1 = 1.8F;float raz_m1 = 0.0F;
        int a = 1, b = 2,c = 3,d = 4;
        float aa = 4.5F; float bb = 5.5F; float cc = 6.5F;float f15 = 1.5F;
        BestROI1 br1 = new BestROI1(0.00F,0,0,0);BestROI1 br2 = new BestROI1(0.00F,0,0,0);
        BestROI1 br3 = new BestROI1(0.00F,0,0,0);BestROI1 br4 = new BestROI1(0.00F,0,0,0);
        BestROI1 br5 = new BestROI1(0.00F,0,0,0);BestROI1 br6 = new BestROI1(0.00F,0,0,0);
        BestROI1 br7 = new BestROI1(0.00F,0,0,0);BestROI1 br8 = new BestROI1(0.00F,0,0,0);
        BestROI1 br9 = new BestROI1(0.00F,0,0,0);BestROI1 br10 = new BestROI1(0.00F,0,0,0);
        BestROI1 br11 = new BestROI1(0.00F,0,0,0);BestROI1 br12 = new BestROI1(0.00F,0,0,0);
        BestROI1 br13 = new BestROI1(0.00F,0,0,0);BestROI1 br14 = new BestROI1(0.00F,0,0,0);
        BestROI1 br15 = new BestROI1(0.00F,0,0,0);BestROI1 br16 = new BestROI1(0.00F,0,0,0);
        BestROI1 br17 = new BestROI1(0.00F,0,0,0);BestROI1 br18 = new BestROI1(0.00F,0,0,0);
        BestROI1 br19 = new BestROI1(0.00F,0,0,0);BestROI1 br20 = new BestROI1(0.00F,0,0,0);
        BestROI1 br21 = new BestROI1(0.00F,0,0,0);BestROI1 br22 = new BestROI1(0.00F,0,0,0);
        BestROI1 br23 = new BestROI1(0.00F,0,0,0);BestROI1 br24 = new BestROI1(0.00F,0,0,0);
        BestROI1 br25 = new BestROI1(0.00F,0,0,0);BestROI1 br26 = new BestROI1(0.00F,0,0,0);
        BestROI1 br27 = new BestROI1(0.00F,0,0,0);BestROI1 br28 = new BestROI1(0.00F,0,0,0);

        for (MatchWithStat m : allmatches_from_base_with_stat.values()) {
            if (m.liga().equals(liga)) {

                int sch1 = m.c1p1() + m.c1p2() + m.c1p3();
                int sch2 = m.c2p1() + m.c2p2() + m.c2p3();
                Total df = df4(m.c1(), m.c2(), m.date(), metod);
                int f1 = (int) (df.t1() - df.t2()); int f1_rs = sch1 - sch2;
                int f2 = (int) (df.t2() - df.t1()); int f2_rs = sch2 - sch1;

                if(df.t1() != 0){
                    switch ((int) df.t1()) {
                        case 1 -> {
                            br1 = ind_total(a, (int) df.t1(), sch1, roi_for_tb_1, br1, true);
                        }
                        case 2 -> {
                            br2 = ind_total(b, (int) df.t1(), sch1, roi_for_tb_2, br2, true);
                            br5 = ind_total(b, (int) df.t1(), sch1, roi_for_tm_2, br5, false);
                        }
                        case 3 -> {
                            br3 = ind_total(c, (int) df.t1(), sch1, roi_for_tb_3, br3, true);
                            br6 = ind_total(c, (int) df.t1(), sch1, roi_for_tm_3, br6, false);
                        }
                        case 4 -> {
                            br4 = ind_total(d, (int) df.t1(), sch1, roi_for_tb_4, br4, true);
                            br7 = ind_total(d, (int) df.t1(), sch1, roi_for_tm_4, br7, false);
                        }
                    }
                }
                if(df.t2() != 0){
                    switch ((int) df.t2()) {
                        case 1 -> {
                            br8 = ind_total(a, (int) df.t2(), sch2, roi_for_tb_1, br8, true);
                        }
                        case 2 -> {
                            br9 = ind_total(b, (int) df.t2(), sch2, roi_for_tb_2, br9, true);
                            br12 = ind_total(b, (int) df.t2(), sch2, roi_for_tm_2, br12, false);
                        }
                        case 3 -> {
                            br10 = ind_total(c, (int) df.t2(), sch2, roi_for_tb_3, br10, true);
                            br13 = ind_total(c, (int) df.t2(), sch2, roi_for_tm_3, br13, false);
                        }
                        case 4 -> {
                            br11 = ind_total(d, (int) df.t2(), sch2, roi_for_tb_4, br11, true);
                            br14 = ind_total(d, (int) df.t2(), sch2, roi_for_tm_4, br14, false);
                        }
                    }
                }
                if (m.kof() != null) {
                    if (m.kof().f115() != 0 && m.kof().tb55() > tb_m1 && m.kof().f115() - m.kof().f215() > raz_m1) {
                        br27 = fora_met1(f15, f1, f1_rs, (float) m.kof().f115(), (float) m.kof().f115(), br27, true, true);
                    }
                    if (m.kof().f215() != 0 && m.kof().tb55() > tb_m1 && m.kof().f215() - m.kof().f115() > raz_m1) {
                        br28 = fora_met1(f15, f2, f2_rs, (float) m.kof().f215(), (float) m.kof().f215(), br28, true, true);
                    }
                    m_br1.put("Ф15",br27);m_br1.put("Ф25",br28);
                    if(df.t1() != 0 && df.t2() != 0) {
                        int all_tot_sch = (int) (df.t1() + df.t2());
                        int all_tot_rs = sch1 + sch2;
                        if (m.kof().tb45() != 0) {
                            br23 = all_total(aa, all_tot_sch, all_tot_rs, (float) m.kof().tb45(), (float) m.kof().tm45(), br23, true, true);
                        }
                        if (m.kof().tm45() != 0) {
                            br24 = all_total(aa, all_tot_sch, all_tot_rs, (float) m.kof().tm45(), (float) m.kof().tm45(), br24, false, true);
                        }

                        if (m.kof().tb55() != 0) {
                            br19 = all_total(bb, all_tot_sch, all_tot_rs, (float) m.kof().tb55(), (float) m.kof().tm55(), br19, true, true);

                        }

                        if (m.kof().tm55() != 0) {
                            br20 = all_total(bb, all_tot_sch, all_tot_rs, (float) m.kof().tm55(), (float) m.kof().tm55(), br20, false, true);
                        }
                        if (m.kof().tb65() != 0) {
                            br21 = all_total(cc, all_tot_sch, all_tot_rs, (float) m.kof().tb65(), (float) m.kof().tm65(), br21, true, true);
                        }
                        if (m.kof().tm65() != 0) {
                            br22 = all_total(cc, all_tot_sch, all_tot_rs, (float) m.kof().tm65(), (float) m.kof().tm65(), br22, false, true);
                        }

                        if (m.kof().f115() != 0) {
                            br15 = all_fora(f15, f1, f1_rs, (float) m.kof().f115(), (float) m.kof().f115(), br15, true, true);
                        }
                        if (m.kof().f215() != 0) {
                            br16 = all_fora(f15, f2, f2_rs, (float) m.kof().f215(), (float) m.kof().f215(), br16, true, true);
                        }

                        if (m.kof().f115() != 0 && m.kof().tb55() > tb_m1 && m.kof().f115() - m.kof().f215() > raz_m1) {
                            br25 = all_fora(f15, f1, f1_rs, (float) m.kof().f115(), (float) m.kof().f115(), br25, true, true);
                        }
                        if (m.kof().f215() != 0 && m.kof().tb55() > tb_m1 && m.kof().f215() - m.kof().f115() > raz_m1) {
                            br26 = all_fora(f15, f2, f2_rs, (float) m.kof().f215(), (float) m.kof().f215(), br26, true, true);
                        }

                    }
                    m_br1.put("Фора115",br25);m_br1.put("Фора215",br26);
                }}

        }
        m_br.put(metod, new BROI1(br1,br2,br3,br4,br5,br6,br7,br8,br9,br10,br11,br12,br13,br14,br15,br16,br17,br18,br19,br20,br21,br22,br23,br24));

    }
    BestROI1 changeStat(String liga,String metod,String br) throws SQLException {
        getAllMatchFromBaseWithSat(liga);

        float tb_m1 = 1.8F;float raz_m1 = 0.0F;
        int a = 1, b = 2,c = 3,d = 4;
        float aa = 4.5F; float bb = 5.5F; float cc = 6.5F;float f15 = 1.5F;
        BestROI1 br1 = new BestROI1(0.00F,0,0,0);


        for (MatchWithStat m : allmatches_from_base_with_stat.values()) {
            if (m.liga().equals(liga)) {

                int sch1 = m.c1p1() + m.c1p2() + m.c1p3();
                int sch2 = m.c2p1() + m.c2p2() + m.c2p3();
                Total df = df4(m.c1(), m.c2(), m.date(), metod);
                int f1 = (int) (df.t1() - df.t2()); int f1_rs = sch1 - sch2;
                int f2 = (int) (df.t2() - df.t1()); int f2_rs = sch2 - sch1;


                if (m.kof() != null) {
                    if (br.equals("Ф1(1,5)")){
                        if (m.kof().f115() != 0 && m.kof().tb55() > tb_m1 && m.kof().f115() - m.kof().f215() > raz_m1) {
                            br1 = fora_met1(f15, f1, f1_rs, (float) m.kof().f115(), (float) m.kof().f115(), br1, true, false);
                        }}
                    if (br.equals("Ф2(1,5)")){
                        if (m.kof().f215() != 0 && m.kof().tb55() > tb_m1 && m.kof().f215() - m.kof().f115() > raz_m1) {
                            br1 = fora_met1(f15, f2, f2_rs, (float) m.kof().f215(), (float) m.kof().f215(), br1, true, false);
                        }}

                    if(df.t1() != 0 && df.t2() != 0) {
                        int all_tot_sch = (int) (df.t1() + df.t2());
                        int all_tot_rs = sch1 + sch2;
                        if (br.equals("ТБ(4,5)")){
                            if (m.kof().tb45() != 0) {
                                br1 = all_total(aa, all_tot_sch, all_tot_rs, (float) m.kof().tb45(), (float) m.kof().tm45(), br1, true, false);
                            }}
                        if (br.equals("ТМ(4,5)")){
                            if (m.kof().tm45() != 0) {
                                br1 = all_total(aa, all_tot_sch, all_tot_rs, (float) m.kof().tm45(), (float) m.kof().tm45(), br1, false, false);
                            }}
                        if (br.equals("ТБ(5,5)")){
                            if (m.kof().tb55() != 0) {
                                br1 = all_total(bb, all_tot_sch, all_tot_rs, (float) m.kof().tb55(), (float) m.kof().tm55(), br1, true, false);

                            }}
                        if (br.equals("ТМ(5,5)")){
                            if (m.kof().tm55() != 0) {
                                br1 = all_total(bb, all_tot_sch, all_tot_rs, (float) m.kof().tm55(), (float) m.kof().tm55(), br1, false, false);
                            }}
                        if (br.equals("ТБ(6,5)")){
                            if (m.kof().tb65() != 0) {
                                br1 = all_total(cc, all_tot_sch, all_tot_rs, (float) m.kof().tb65(), (float) m.kof().tm65(), br1, true, false);
                            }}
                        if (br.equals("ТМ(6,5)")){
                            if (m.kof().tm65() != 0) {
                                br1 = all_total(cc, all_tot_sch, all_tot_rs, (float) m.kof().tm65(), (float) m.kof().tm65(), br1, false, false);
                            }}

                       /* if (m.kof().f115() != 0) {
                            br15 = all_fora(f15, f1, f1_rs, (float) m.kof().f115(), (float) m.kof().f115(), br15, true, true);
                        }
                        if (m.kof().f215() != 0) {
                            br16 = all_fora(f15, f2, f2_rs, (float) m.kof().f215(), (float) m.kof().f215(), br16, true, true);
                        }

                        if (m.kof().f115() != 0 && m.kof().tb55() > tb_m1 && m.kof().f115() - m.kof().f215() > raz_m1) {
                            br25 = all_fora(f15, f1, f1_rs, (float) m.kof().f115(), (float) m.kof().f115(), br25, true, true);
                        }
                        if (m.kof().f215() != 0 && m.kof().tb55() > tb_m1 && m.kof().f215() - m.kof().f115() > raz_m1) {
                            br26 = all_fora(f15, f2, f2_rs, (float) m.kof().f215(), (float) m.kof().f215(), br26, true, true);
                        }*/

                    }

                }}

        }


        return br1;
    }
    Map<String,BestROI1> changeStat1(String liga,String metod,List<String> br) throws SQLException {
        getAllMatchFromBaseWithSat(liga);

        float tb_m1 = 1.8F;float raz_m1 = 0.0F;
        int a = 1, b = 2,c = 3,d = 4;
        float aa = 4.5F; float bb = 5.5F; float cc = 6.5F;float f15 = 1.5F;
        BestROI1 br1 = new BestROI1(0.00F,0,0,0);
        BestROI1 br2 = new BestROI1(0.00F,0,0,0);
        BestROI1 br3 = new BestROI1(0.00F,0,0,0);
        BestROI1 br4 = new BestROI1(0.00F,0,0,0);
        BestROI1 br5 = new BestROI1(0.00F,0,0,0);
        BestROI1 br6 = new BestROI1(0.00F,0,0,0);
        BestROI1 br7 = new BestROI1(0.00F,0,0,0);
        BestROI1 br8 = new BestROI1(0.00F,0,0,0);

        for (MatchWithStat m : allmatches_from_base_with_stat.values()) {
            if (m.liga().equals(liga)) {

                int sch1 = m.c1p1() + m.c1p2() + m.c1p3();
                int sch2 = m.c2p1() + m.c2p2() + m.c2p3();
                Total df = df4(m.c1(), m.c2(), m.date(), metod);
                int f1 = (int) (df.t1() - df.t2()); int f1_rs = sch1 - sch2;
                int f2 = (int) (df.t2() - df.t1()); int f2_rs = sch2 - sch1;


                if (m.kof() != null) {
                    if (br.contains("Ф1(1,5)")){
                        if (m.kof().f115() != 0 && m.kof().tb55() > tb_m1 && m.kof().f115() - m.kof().f215() > raz_m1) {
                            br1 = fora_met1(f15, f1, f1_rs, (float) m.kof().f115(), (float) m.kof().f115(), br1, true, false);
                        }}
                    if (br.contains("Ф2(1,5)")){
                        if (m.kof().f215() != 0 && m.kof().tb55() > tb_m1 && m.kof().f215() - m.kof().f115() > raz_m1) {
                            br2 = fora_met1(f15, f2, f2_rs, (float) m.kof().f215(), (float) m.kof().f215(), br2, true, false);
                        }}

                    if(df.t1() != 0 && df.t2() != 0) {
                        int all_tot_sch = (int) (df.t1() + df.t2());
                        int all_tot_rs = sch1 + sch2;
                        if (br.contains("ТБ(4,5)")){
                            if (m.kof().tb45() != 0) {
                                br3 = all_total(aa, all_tot_sch, all_tot_rs, (float) m.kof().tb45(), (float) m.kof().tm45(), br3, true, false);
                            }}
                        if (br.contains("ТМ(4,5)")){
                            if (m.kof().tm45() != 0) {
                                br4 = all_total(aa, all_tot_sch, all_tot_rs, (float) m.kof().tm45(), (float) m.kof().tm45(), br4, false, false);
                            }}
                        if (br.contains("ТБ(5,5)")){
                            if (m.kof().tb55() != 0) {
                                br5 = all_total(bb, all_tot_sch, all_tot_rs, (float) m.kof().tb55(), (float) m.kof().tm55(), br5, true, false);

                            }}
                        if (br.contains("ТМ(5,5)")){
                            if (m.kof().tm55() != 0) {
                                br6 = all_total(bb, all_tot_sch, all_tot_rs, (float) m.kof().tm55(), (float) m.kof().tm55(), br6, false, false);
                            }}
                        if (br.contains("ТБ(6,5)")){
                            if (m.kof().tb65() != 0) {
                                br7 = all_total(cc, all_tot_sch, all_tot_rs, (float) m.kof().tb65(), (float) m.kof().tm65(), br7, true, false);
                            }}
                        if (br.contains("ТМ(6,5)")){
                            if (m.kof().tm65() != 0) {
                                br8 = all_total(cc, all_tot_sch, all_tot_rs, (float) m.kof().tm65(), (float) m.kof().tm65(), br8, false, false);
                            }}

                       /* if (m.kof().f115() != 0) {
                            br15 = all_fora(f15, f1, f1_rs, (float) m.kof().f115(), (float) m.kof().f115(), br15, true, true);
                        }
                        if (m.kof().f215() != 0) {
                            br16 = all_fora(f15, f2, f2_rs, (float) m.kof().f215(), (float) m.kof().f215(), br16, true, true);
                        }

                        if (m.kof().f115() != 0 && m.kof().tb55() > tb_m1 && m.kof().f115() - m.kof().f215() > raz_m1) {
                            br25 = all_fora(f15, f1, f1_rs, (float) m.kof().f115(), (float) m.kof().f115(), br25, true, true);
                        }
                        if (m.kof().f215() != 0 && m.kof().tb55() > tb_m1 && m.kof().f215() - m.kof().f115() > raz_m1) {
                            br26 = all_fora(f15, f2, f2_rs, (float) m.kof().f215(), (float) m.kof().f215(), br26, true, true);
                        }*/

                    }

                }}

        }

        if (br.contains("Ф1(1,5)")){mm.put(metod + " Ф1(1,5)",br1);}
        if (br.contains("Ф2(1,5)")){mm.put(metod + " Ф2(1,5)",br2);}
        if (br.contains("ТБ(4,5)")){mm.put(metod + " ТБ(4,5)",br3);}
        if (br.contains("ТМ(4,5)")){mm.put(metod + " ТМ(4,5)",br4);}
        if (br.contains("ТБ(5,5)")){mm.put(metod + " ТБ(5,5)",br5);}
        if (br.contains("ТМ(5,5)")){mm.put(metod + " ТМ(5,5)",br6);}
        if (br.contains("ТБ(6,5)")){mm.put(metod + " ТБ(6,5)",br7);}
        if (br.contains("ТМ(6,5)")){mm.put(metod + " ТМ(6,5)",br8);}

        return mm;
    }

    BestROI1 ind_total(int a, int sch, int rs,float roi, BestROI1 br, boolean bm){
        int w = 0, b = 0, l = 0;float prib = 0;
        if(a==sch){
            if(sch == rs) {
                b = br.back() + 1;prib=br.ROI();w=br.win();l=br.lose();}else {
                b = br.back();}
            if (bm) {
                if (sch < rs) {w = br.win() + 1;prib = br.ROI() + roi - 1;l=br.lose();}
                if (sch > rs) {l = br.lose() + 1;prib = br.ROI() - 1;w=br.win();}
            } else {
                if(sch > rs) {w = br.win() + 1;prib = br.ROI() + roi - 1;l=br.lose();}
                if(sch < rs) {l = br.lose() + 1;prib = br.ROI() - 1;w=br.win();}}}
        return new BestROI1(prib,w,l,b);
    }
    BestROI1 all_total(float a, int sch, int rs, float roi_pr,float roi_obr, BestROI1 br, boolean bm, boolean pr_or_obr){
        int w = 0,l = 0;float prib = 0;
        if (bm) {
            if (sch > a){
                if(pr_or_obr){
                    if (rs > a) {w = br.win() + 1;prib = br.ROI() + roi_pr - 1;l=br.lose();
                    } else { l = br.lose() + 1;prib = br.ROI() - 1;w=br.win();}
                } else {
                    if (rs < a) {w = br.win() + 1;prib = br.ROI() + roi_obr - 1;l=br.lose();}
                    else { l = br.lose() + 1;prib = br.ROI() - 1;w=br.win();}}
            }
            else {w=br.win();l=br.lose();prib = br.ROI();}
        } else {
            if (sch < a){
                if(pr_or_obr){
                    if (rs < a) {w = br.win() + 1;prib = br.ROI() + roi_pr - 1;l=br.lose();}
                    else { l = br.lose() + 1;prib = br.ROI() - 1;w=br.win();}
                } else {
                    if (rs > a) {w = br.win() + 1;prib = br.ROI() + roi_obr - 1;l=br.lose();}
                    else { l = br.lose() + 1;prib = br.ROI() - 1;w=br.win();}}
            }
            else {w=br.win();l=br.lose();prib = br.ROI();}
        }
        return new BestROI1(prib,w,l,0);
    }
    BestROI1 all_fora(float a, int sch, int rs, float roi_pr,float roi_obr, BestROI1 br, boolean bm, boolean pr_or_obr){
        int w = 0,l = 0;float prib = 0;
        if (bm) {
            if (sch + a > 0){
                if(pr_or_obr){
                    if (rs + a > 0) {w = br.win() + 1;prib = br.ROI() + roi_pr - 1;l=br.lose();
                    } else { l = br.lose() + 1;prib = br.ROI() - 1;w=br.win();}
                } else {
                    if (rs + a < 0) {w = br.win() + 1;prib = br.ROI() + roi_obr - 1;l=br.lose();}
                    else { l = br.lose() + 1;prib = br.ROI() - 1;w=br.win();}}
            }
            else {w=br.win();l=br.lose();prib = br.ROI();}
        } else {
            /*if (sch < a){
                if(pr_or_obr){
                    if (rs < a) {w = br.win() + 1;prib = br.ROI() + roi_pr - 1;l=br.lose();}
                    else { l = br.lose() + 1;prib = br.ROI() - 1;w=br.win();}
                } else {
                    if (rs > a) {w = br.win() + 1;prib = br.ROI() + roi_obr - 1;l=br.lose();}
                    else { l = br.lose() + 1;prib = br.ROI() - 1;w=br.win();}}
            }
            else {w=br.win();l=br.lose();prib = br.ROI();}*/
        }
        return new BestROI1(prib,w,l,0);
    }
    BestROI1 fora_met1(float a, int sch, int rs, float roi_pr,float roi_obr, BestROI1 br, boolean bm, boolean pr_or_obr){
        int w = 0,l = 0;float prib = 0;
        if (bm) {

            if(pr_or_obr){
                if (rs + a > 0) {w = br.win() + 1;prib = br.ROI() + roi_pr - 1;l=br.lose();
                } else { l = br.lose() + 1;prib = br.ROI() - 1;w=br.win();}
            } else {
                if (rs + a < 0) {w = br.win() + 1;prib = br.ROI() + roi_obr - 1;l=br.lose();}
                else { l = br.lose() + 1;prib = br.ROI() - 1;w=br.win();}}

        } else {
            /*if (sch < a){
                if(pr_or_obr){
                    if (rs < a) {w = br.win() + 1;prib = br.ROI() + roi_pr - 1;l=br.lose();}
                    else { l = br.lose() + 1;prib = br.ROI() - 1;w=br.win();}
                } else {
                    if (rs > a) {w = br.win() + 1;prib = br.ROI() + roi_obr - 1;l=br.lose();}
                    else { l = br.lose() + 1;prib = br.ROI() - 1;w=br.win();}}
            }
            else {w=br.win();l=br.lose();prib = br.ROI();}*/
        }
        return new BestROI1(prib,w,l,0);
    }
    BestROI1 tb_period(int a, int sch, int rs_1p,int rs_2p,int rs_3p, float roi_pr,float roi_obr, BestROI1 br, boolean bm, boolean pr_or_obr){
        int w = 0,l = 0;float prib = 0;int b = 0;float st15 = 1.5F;float st2 = 2.0F;float st = 0.0F;
        if (bm) {
            switch (a){
                case 1 -> {if(rs_1p<st){l = br.lose() + 1;prib=br.ROI() - 1;w=br.win();b=br.back();}else
                if(rs_1p==st){l = br.lose();prib=br.ROI();w=br.win();b=br.back()+1;}else {l = br.lose();prib=br.ROI() + st - 1;w=br.win()+1;b=br.back();}}
                case 2 -> {if(rs_1p<st && rs_2p<st){l = br.lose() + 1;prib=br.ROI() - 1;w=br.win();b=br.back();}else
                if(rs_1p<st && rs_1p==st){l = br.lose();prib=br.ROI();w=br.win();b=br.back()+1;}else if(rs_1p<st && rs_1p>st)
                {l = br.lose();prib=br.ROI() + st - 1;w=br.win()+1;b=br.back();}}
                case 3 -> {if(rs_1p<st && rs_2p<st && rs_3p<st){l = br.lose() + 1;prib=br.ROI() - 1;w=br.win();b=br.back();}else
                if(rs_1p<st && rs_2p<st && rs_1p==st){l = br.lose();prib=br.ROI();w=br.win();b=br.back()+1;}else if(rs_1p<st && rs_2p<st && rs_1p>st)
                {l = br.lose();prib=br.ROI() + st - 1;w=br.win()+1;b=br.back();}}
            }
        } else {
            /*if (sch < a){
                if(pr_or_obr){
                    if (rs < a) {w = br.win() + 1;prib = br.ROI() + roi_pr - 1;l=br.lose();}
                    else { l = br.lose() + 1;prib = br.ROI() - 1;w=br.win();}
                } else {
                    if (rs > a) {w = br.win() + 1;prib = br.ROI() + roi_obr - 1;l=br.lose();}
                    else { l = br.lose() + 1;prib = br.ROI() - 1;w=br.win();}}
            }
            else {w=br.win();l=br.lose();prib = br.ROI();}*/
        }
        return new BestROI1(prib,w,l,b);
    }


    public void bestMetods(String liga, boolean roi_or_prib) throws SQLException, IOException {
        ResultSet res1 = searchLastMatch2(liga);
        if(searchLastMatch(liga)){

            while (res1.next()){
                dsdsds(res1.getString(4));
                dsdsds1(res1.getString(5));

            }
        } else {
            System.out.println("Старт расчёта");
            if (res1.next()) {
                System.out.println("Предыдущий расчёт счёта составил - " + Long.parseLong(res1.getString(7)) / 60000 + " минут");
            } else {
                System.out.println("Нет данных по расчёту времени");
            }
        }
        BestROI br1 = new BestROI("",0.00F,0,0,0);BestROI br2 = new BestROI("",0.00F,0,0,0);
        BestROI br3 = new BestROI("",0.00F,0,0,0);BestROI br4 = new BestROI("",0.00F,0,0,0);
        BestROI br5 = new BestROI("",0.00F,0,0,0);BestROI br6 = new BestROI("",0.00F,0,0,0);
        BestROI br7 = new BestROI("",0.00F,0,0,0);BestROI br8 = new BestROI("",0.00F,0,0,0);
        BestROI br9 = new BestROI("",0.00F,0,0,0);BestROI br10 = new BestROI("",0.00F,0,0,0);
        BestROI br11 = new BestROI("",0.00F,0,0,0);BestROI br12 = new BestROI("",0.00F,0,0,0);
        BestROI br13 = new BestROI("",0.00F,0,0,0);BestROI br14 = new BestROI("",0.00F,0,0,0);
        BestROI br15 = new BestROI("",0.00F,0,0,0);BestROI br16 = new BestROI("",0.00F,0,0,0);
        BestROI br17 = new BestROI("",0.00F,0,0,0);BestROI br18 = new BestROI("",0.00F,0,0,0);
        BestROI br19 = new BestROI("",0.00F,0,0,0);BestROI br20 = new BestROI("",0.00F,0,0,0);
        BestROI br21 = new BestROI("",0.00F,0,0,0);BestROI br22 = new BestROI("",0.00F,0,0,0);
        BestROI br23 = new BestROI("",0.00F,0,0,0);BestROI br24 = new BestROI("",0.00F,0,0,0);
        BestROI br25 = new BestROI("",0.00F,0,0,0);BestROI br26 = new BestROI("",0.00F,0,0,0);
        BestROI br27 = new BestROI("",0.00F,0,0,0);BestROI br28 = new BestROI("",0.00F,0,0,0);
        for (String metod : metodlist) {
            br1 = bestROI(br1, m_br.get(metod).tb115(), metod, roi_or_prib);
            br2 = bestROI(br2, m_br.get(metod).tb125(), metod, roi_or_prib);
            br3 = bestROI(br3, m_br.get(metod).tb135(), metod, roi_or_prib);
            br4 = bestROI(br4, m_br.get(metod).tb145(), metod, roi_or_prib);
            br5 = bestROI(br5, m_br.get(metod).tm125(), metod, roi_or_prib);
            br6 = bestROI(br6, m_br.get(metod).tm135(), metod, roi_or_prib);
            br7 = bestROI(br7, m_br.get(metod).tm145(), metod, roi_or_prib);
            br8 = bestROI(br8, m_br.get(metod).tb215(), metod, roi_or_prib);
            br9 = bestROI(br9, m_br.get(metod).tb225(), metod, roi_or_prib);
            br10 = bestROI(br10, m_br.get(metod).tb235(), metod, roi_or_prib);
            br11 = bestROI(br11, m_br.get(metod).tb245(), metod, roi_or_prib);
            br12 = bestROI(br12, m_br.get(metod).tm225(), metod, roi_or_prib);
            br13 = bestROI(br13, m_br.get(metod).tm235(), metod, roi_or_prib);
            br14 = bestROI(br14, m_br.get(metod).tm245(), metod, roi_or_prib);
            br15 = bestROI(br15, m_br.get(metod).f115(), metod, roi_or_prib);
            br16 = bestROI(br16, m_br.get(metod).f215(), metod, roi_or_prib);
            br17 = bestROI(br17, m_br.get(metod).f11(), metod, roi_or_prib);
            br18 = bestROI(br18, m_br.get(metod).f21(), metod, roi_or_prib);
            br19 = bestROI(br19, m_br.get(metod).tb55(), metod, roi_or_prib);
            br20 = bestROI(br20, m_br.get(metod).tm55(), metod, roi_or_prib);
            br21 = bestROI(br21, m_br.get(metod).tb65(), metod, roi_or_prib);
            br22 = bestROI(br22, m_br.get(metod).tm65(), metod, roi_or_prib);
            br23 = bestROI(br23, m_br.get(metod).tb45(), metod, roi_or_prib);
            br24 = bestROI(br24, m_br.get(metod).tm45(), metod, roi_or_prib);
        }
        map.put(liga, new BROI(br1,br2,br3,br4,br5,br6,br7,br8,br9,br10,br11,br12,br13,br14,br15,br16,br17,br18,br19,br20,br21,br22,br23,br24));
    }
    BestROI bestROI(BestROI br, BestROI1 br1, String metod, boolean roi_or_prib){
        String m = br.metod();float roi = br.ROI();int w = br.win(), l = br.lose(), b = br.back();
        if(br1 != null){
            if(roi_or_prib){

                if(w+b+l != 0){
                    if(roi/(w+b+l) < br1.ROI()/(br1.win()+br1.lose()+br1.back())){
                        m = metod; roi = br1.ROI(); w = br1.win(); l = br1.lose(); b = br1.back();
                    }} else {
                    m = metod; roi = br1.ROI(); w = br1.win(); l = br1.lose(); b = br1.back();
                }
            } else {
                if(roi < br1.ROI()){
                    m = metod; roi = br1.ROI(); w = br1.win(); l = br1.lose(); b = br1.back();
                }
            }}
        return new BestROI(m,roi,w,l,b);
    }
    //общие
    String removeName(String c1, String c2){
        String n1 = c1;

        if(c2.contains("ХоккейusСШААХЛ") || c2.contains("АХЛ")){

        }
        else {
            if (n1.contains("Айс Тайгерс")){
                n1 ="Нюрнберг";}
            if (n1.equals("Магнитогорск")){
                n1 ="Металлург Магнитогорск";}
            if (n1.equals("Спартак Москва")){
                n1 ="Спартак";}
            if (n1.equals("Торпедо")){
                n1 ="Торпедо Нижний Новгород";}
            if (n1.equals("Миннесота")){
                n1 ="Миннесота Уайлд";}
            if (n1.equals("Нью-Джерси")){
                n1 ="Нью-Джерси Девилз";}
            if (n1.equals("Шанхайские Драконы")){
                n1 ="Шанхай Дрэгонс";}
            if (n1.equals("Колорадо")){
                n1 ="Колорадо Эвеланш";}
            if (n1.equals("Даллас")){
                n1 ="Даллас Старз";}
            if (n1.equals("Коламбус")){
                n1 ="Коламбус Блю Джекетс";}
            if (n1.equals("Нэшвилл")){
                n1 ="Нэшвилл Предаторз";}
            if (n1.equals("Анахайм")){
                n1 ="Анахайм Дакс";}
            if (n1.equals("Сент-Луис")){
                n1 ="Сент-Луис Блюз";}
            if (n1.equals("Лос-Анджелес")){
                n1 ="Лос-Анджелес Кингз";}
            if (n1.equals("Бостон")){
                n1 ="Бостон Брюинз";}
            if (n1.equals("Флорида")){
                n1 ="Флорида Пантерз";}
            if (n1.equals("Айлендерс")){
                n1 ="Нью-Йорк Айлендерс";}
            if (n1.equals("Сан-Хосе")){
                n1 ="Сан-Хосе Шаркс";}
            if (n1.equals("Вашингтон")){
                n1 ="Вашингтон Кэпиталз";}
            if (n1.equals("Сиэтл")){
                n1 ="Сиэтл Кракен";}
            if (n1.equals("Оттава")){
                n1 ="Оттава Сенаторз";}
            if (n1.equals("Эдмонтон")){
                n1 ="Эдмонтон Ойлерз";}
            if (n1.equals("Питтсбург")){
                n1 ="Питтсбург Пингвинз";}
            if (n1.equals("Ванкувер")){
                n1 ="Ванкувер Кэнакс";}
            if (n1.equals("Торонто")){
                n1 ="Торонто Мейпл Лифс";}
            if (n1.equals("Чикаго")){
                n1 ="Чикаго Блэкхокс";}
            if (n1.equals("Вегас")){
                n1 ="Вегас Голден Найтс";}
            if (n1.equals("Каролина")){
                n1 ="Каролина Харрикейнз";}
            if (n1.equals("Калгари")){
                n1 ="Калгари Флеймз";}
            if (n1.equals("Виннипег")){
                n1 ="Виннипег Джетс";}
            if (n1.equals("Монреаль")){
                n1 ="Монреаль Канадиенс";}
            if (n1.equals("Тампа-Бэй")){
                n1 ="Тампа-Бэй Лайтнинг";}
            if (n1.equals("Баффало")){
                n1 ="Баффало Сейбрз";}
            if (n1.equals("Рейнджерс")){
                n1 ="Нью-Йорк Рейнджерс";}
            if (n1.equals("Филадельфия")){
                n1 ="Филадельфия Флайерз";}
            if (n1.equals("Детройт")){
                n1 ="Детройт Ред Уингз";}}

        return n1;
    }
    Date dateIN(String str){
        return Date.valueOf(str.substring(6,10) + "-" + str.substring(3,5) + "-" + str.substring(0,2));
    }
    public String searchLiga(String command){
        String liga = "";
        if (allmatches_from_base.isEmpty()){
            getAllMatchFromBase();
        }
        for (Match m: allmatches_from_base.values()){
            if(m.c1().equals(command) || m.c2().equals(command)){
                liga = m.liga();break;
            }
        }
        return liga;
    }
    public boolean sortMatches(Date date, String c1, String c2){
        boolean f = false;
        allmatches_from_base.clear();
        getAllMatchFromBase();
        for (Match m: allmatches_from_base.values()) {
            if (m.date().equals(date) && m.c1().equals(c1) && m.c2().equals(c2)) {
                f = true;break;
            } else {
                f = false;
            }
        }
        return f;
    }
    public Date modernDate(String str){
        return Date.valueOf(str.substring(6,10) + "-" + str.substring(3,5) + "-" + str.substring(0,2));
    }

    //расчёт методов
    public Total df4(String command1, String command2, Date date, String metod) throws SQLException {
        Date date_season = Date.valueOf("2025-09-01");
        if (seg == 0 || shg == 0){
            ResultSet resultSet = searchG(searchLiga(command1));
            while (resultSet.next()){
                int col = resultSet.getInt(7)/2;
                if (col != 0){
                    shg = (resultSet.getInt(1) + resultSet.getInt(2) + resultSet.getInt(3))/col;
                    seg = (resultSet.getInt(4) + resultSet.getInt(5) + resultSet.getInt(6))/col;
                    /*System.out.println(shg);*/}
            }
        }
        Map<Integer, Static> sm = new HashMap<>();
        int t1 = 0; int t2 = 0;
        if (metod.equals("Метод7")){
            sm.put(1111,df7(command1,date_season));sm.put(2222,df7(command1,date_season));
        } else
        if (metod.equals("Метод4")){
            sm.put(345, df6(command1,command2,date,5));
        } else {
            sm.put(110, df5(command1, date, 10));
            sm.put(15, df5(command1, date, 5));
            sm.put(13, df5(command1, date, 3));
            sm.put(12, df5(command1, date, 2));
            sm.put(11, df5(command1, date, 1));

            sm.put(210, df5(command2, date, 10));
            sm.put(25, df5(command2, date, 5));
            sm.put(23, df5(command2, date, 3));
            sm.put(22, df5(command2, date, 2));
            sm.put(21, df5(command2, date, 1));

        }



        //Метод1
        if (metod.equals("Метод1")){
            if (sm.get(11).agh() == sm.get(13).agh() && sm.get(15).agh() == sm.get(110).agh() && sm.get(13).agh() == sm.get(15).agh())
            {
                t1 = (int) sm.get(11).agh();
            }
            if (sm.get(21).age() == sm.get(23).age() == sm.get(25).age() < sm.get(210).age()){
                t2 = (int) sm.get(21).age();
            }}
        if (metod.equals("Метод2")){
            //Метод2
            if ((sm.get(15).agh() + sm.get(15).age()) < (sm.get(13).agh() + sm.get(13).age()) &&
                    (sm.get(13).agh() + sm.get(13).age()) < (sm.get(11).agh() + sm.get(11).age()))
            {
                t1 =(int) (sm.get(11).agh() + sm.get(11).age())/2;
            }
            if ((sm.get(25).agh() + sm.get(25).age()) < (sm.get(23).agh() + sm.get(23).age()) &&
                    (sm.get(23).agh() + sm.get(23).age()) < (sm.get(21).agh() + sm.get(21).age()))
            {
                t2 = (int) (sm.get(21).agh() + sm.get(21).age())/2;
            }}

        if (metod.equals("Метод3")){
            //Метод3
            if ((sm.get(11).agh() + sm.get(11).age()) < (sm.get(13).agh() + sm.get(13).age()) &&
                    (sm.get(13).agh() + sm.get(13).age()) <= (sm.get(15).agh() + sm.get(15).age()))
            {
                t1 = (int) (sm.get(15).agh() + sm.get(15).age())/2;
            }
            if ((sm.get(21).agh() + sm.get(21).age()) < (sm.get(23).agh() + sm.get(23).age()) &&
                    (sm.get(23).agh() + sm.get(23).age()) <= (sm.get(25).agh() + sm.get(25).age()))
            {
                t2 = (int) (sm.get(25).agh() + sm.get(25).age())/2;
            }}
        if (metod.equals("Метод4")) {
            //Метод4
            if ((sm.get(345).agh() - sm.get(345).aghmo() > 2)) {
                t1 = (int) (sm.get(345).agh() + 1);
                t2 = (int) (sm.get(345).agemo() - 1);
            } else if ((sm.get(345).agh() - sm.get(345).aghmo() >= 0)) {
                t1 = (int) (sm.get(345).agh());
                t2 = (int) (sm.get(345).agemo());
            } else {
                t1 = (int) (sm.get(345).agh());
                t2 = (int) (sm.get(345).agemo() + 1);
            }
        }
        if (metod.equals("Метод5")) {
            //Метод5
            if ((sm.get(15).agh() + sm.get(15).age()) - (sm.get(25).aghmo() - sm.get(25).agemo()) > 1) {
                t1 = (int) ((sm.get(15).agh() + sm.get(15).age()) / 2 - 1);
            } else if (sm.get(15).agh() - sm.get(15).age() > 1) {
                t1 = (int) (sm.get(15).agh());
            } else if ((sm.get(15).agh() - sm.get(25).agemo() > 1)) {
                t1 = (int) ((sm.get(15).agh() + sm.get(15).age()) / 2 + 1);
            }
            if ((sm.get(25).agh() + sm.get(25).age()) - (sm.get(15).aghmo() - sm.get(15).agemo()) > 1) {
                t2 = (int) ((sm.get(25).agh() + sm.get(25).age()) / 2 - 1);
            } else if (sm.get(25).age() - sm.get(25).agh() >= 0) {
                t2 = (int) (sm.get(25).age());
            } else if ((sm.get(25).age() - sm.get(15).aghmo() > 1)) {
                t2 = (int) ((sm.get(25).agh() + sm.get(25).age()) / 2 + 1);
            }}
        if (metod.equals("Метод6")) {
            //Метод6
            t1 = puan((float) (sm.get(110).agh()*sm.get(210).agemo()*shg), (int) ((int) sm.get(110).agh()*sm.get(210).agemo()*shg))/10;
            t2 = puan((float) (sm.get(210).age()*sm.get(110).aghmo()*seg), (int) ((int) sm.get(210).age()*sm.get(110).aghmo()*seg))/10;
            /*System.out.println(shg + "-" + seg + "," + t1 + "-" + t2 + "," + command1 + "-" + command2);*/
        }
        if (metod.equals("Метод7")) {
            //Метод7
            t1 = (int) (sm.get(1111).agh()+sm.get(1111).age() + sm.get(1111).min_gh() +  sm.get(1111).max_gh())/3;
            t2 = (int) (sm.get(2222).agh()+sm.get(2222).age() + sm.get(2222).min_ge() +  sm.get(1111).max_ge())/3;
            /*System.out.println(shg + "-" + seg + "," + t1 + "-" + t2 + "," + command1 + "-" + command2);*/
        }

        /*if(sm.get(120).agh() + sm.get(110).agh() )*/
        /*System.out.println(command1 + " " + command2 + " " + date);
        System.out.println(sm.get(110).agh() + "," + sm.get(15).agh() + ","+ sm.get(13).agh() + ","+ sm.get(11).agh());
        System.out.println(sm.get(110).age() + "," + sm.get(15).age() + ","+ sm.get(13).age() + ","+ sm.get(11).age());
        System.out.println(sm.get(110).aghmo() + "," + sm.get(15).aghmo() + ","+ sm.get(13).aghmo() + ","+ sm.get(11).aghmo());
        System.out.println(sm.get(210).age() + "," + sm.get(25).age() + ","+ sm.get(23).age() + ","+ sm.get(21).age());
        System.out.println(sm.get(210).agemo() + "," + sm.get(25).agemo() + ","+ sm.get(23).agemo() + ","+ sm.get(21).agemo());*/
        return new Total(t1,t2);
    }
    int puan(float s, int a){
        if (Math.pow(s,a)*Math.exp(-s)/factorial(a) >= 30){
            return a;
        } else {
            return 0;
        }
    }
    int factorial(int a){
        int result = 1;
        for (int i = 1; i <= a; i++) {
            result = result * i;
        }
        return result;
    }
    public Static df5(String command, Date date, int day) throws SQLException {

        int count1ph = 0, count2ph = 0, count3ph = 0;
        int count1pmoh = 0, count2pmoh = 0, count3pmoh = 0;
        int count1pe = 0, count2pe = 0, count3pe = 0;
        int count1pmoe = 0, count2pmoe = 0, count3pmoe = 0;
        int max_gh = 0, max_ge = 0,max_ghmo = 0, max_gemo = 0;
        int min_gh = 20;int min_ge = 20, min_ghmo = 20, min_gemo = 20;
        int count = 0;
        ResultSet res = searchB(day,command, null, date, null);
        while (res.next()){
            count1ph = count1ph +res.getInt(5);count2ph = count2ph +res.getInt(7);count3ph = count3ph +res.getInt(9);
            count1pmoh = count1pmoh +res.getInt(6);count2pmoh = count2pmoh +res.getInt(8);count3pmoh = count3pmoh +res.getInt(10);
            if(res.getInt(5)+res.getInt(7)+res.getInt(9)>max_gh)
            {max_gh = res.getInt(5)+res.getInt(7)+res.getInt(9);}
            if(res.getInt(5)+res.getInt(7)+res.getInt(9)<min_gh)
            {min_gh = res.getInt(5)+res.getInt(7)+res.getInt(9);}
            if(res.getInt(6)+res.getInt(8)+res.getInt(10)>max_ghmo)
            {max_ghmo = res.getInt(6)+res.getInt(8)+res.getInt(10);}
            if(res.getInt(6)+res.getInt(8)+res.getInt(10)<min_ghmo)
            {min_ghmo = res.getInt(6)+res.getInt(8)+res.getInt(10);}
        }
        ResultSet res1 = searchB(day,null, command, date, null);
        while (res1.next()){
            count1pe = count1pe +res1.getInt(6);count2pe = count2pe +res1.getInt(8);count3pe = count3pe +res1.getInt(10);
            count1pmoe = count1pmoe +res1.getInt(5);count2pmoe= count2pmoe +res1.getInt(7);count3pmoe = count3pmoe +res1.getInt(9);
            if(res1.getInt(6)+res1.getInt(8)+res1.getInt(10)>max_ge)
            {max_ge = res1.getInt(6)+res1.getInt(8)+res1.getInt(10);}
            if(res1.getInt(5)+res1.getInt(7)+res1.getInt(9)<min_ge)
            {min_ge = res1.getInt(5)+res1.getInt(7)+res1.getInt(9);}
            if(res1.getInt(6)+res1.getInt(8)+res1.getInt(10)>max_gemo)
            {max_gemo = res1.getInt(6)+res1.getInt(8)+res1.getInt(10);}
            if(res1.getInt(5)+res1.getInt(7)+res1.getInt(9)<min_gemo)
            {min_gemo = res1.getInt(5)+res1.getInt(7)+res1.getInt(9);}
        }

        return new Static((count1ph+count2ph+count3ph)/day, (count1pe+count2pe+count3pe)/day, min_gh, min_ge,
                max_gh, max_ge, (count1pmoh+count2pmoh+count2pmoh)/day, (count1pmoe+count2pmoe+count3pmoe)/day,
                min_ge, min_gemo, max_ge, max_gemo);
    }
    public Static df6(String command1, String command2, Date date, int day) throws SQLException {

        int count1ph = 0, count2ph = 0, count3ph = 0;
        int count1pmoh = 0, count2pmoh = 0, count3pmoh = 0;
        int count1pe = 0, count2pe = 0, count3pe = 0;
        int count1pmoe = 0, count2pmoe = 0, count3pmoe = 0;
        int max_gh = 0, max_ge = 0,max_ghmo = 0, max_gemo = 0;
        int min_gh = 20;int min_ge = 20, min_ghmo = 20, min_gemo = 20;
        ResultSet res = searchE(day,command1, command2, date, null);
        while (res.next()){
            if (res.getString(3).equals(command1)){
                count1ph = count1ph +res.getInt(5);count2ph = count2ph +res.getInt(7);count3ph = count3ph +res.getInt(9);
                count1pmoh = count1pmoh +res.getInt(6);count2pmoh = count2pmoh +res.getInt(8);count3pmoh = count3pmoh +res.getInt(10);
                if(res.getInt(5)+res.getInt(7)+res.getInt(9)>max_gh)
                {max_gh = res.getInt(5)+res.getInt(7)+res.getInt(9);}
                if(res.getInt(5)+res.getInt(7)+res.getInt(9)<min_gh)
                {min_gh = res.getInt(5)+res.getInt(7)+res.getInt(9);}
                if(res.getInt(6)+res.getInt(8)+res.getInt(10)>max_ghmo)
                {max_ghmo = res.getInt(6)+res.getInt(8)+res.getInt(10);}
                if(res.getInt(6)+res.getInt(8)+res.getInt(10)<min_ghmo)
                {min_ghmo = res.getInt(6)+res.getInt(8)+res.getInt(10);
                }}
        }


        return new Static((count1ph+count2ph+count3ph)/day, (count1pe+count2pe+count3pe)/day, min_gh, min_ge,
                max_gh, max_ge, (count1pmoh+count2pmoh+count2pmoh)/day, (count1pmoe+count2pmoe+count3pmoe)/day,
                min_ge, min_gemo, max_ge, max_gemo);
    }
    public Static df7(String command, Date date) throws SQLException {
        int count1ph = 0, count2ph = 0, count3ph = 0;
        int count1pmoh = 0, count2pmoh = 0, count3pmoh = 0;
        int count1pe = 0, count2pe = 0, count3pe = 0;
        int count1pmoe = 0, count2pmoe = 0, count3pmoe = 0;
        int max_gh = 0, max_ge = 0,max_ghmo = 0, max_gemo = 0;
        int min_gh = 20;int min_ge = 20, min_ghmo = 20, min_gemo = 20;
        int count_h = 0;int count_e = 0;
        ResultSet res = searchH(command, null, date, null);
        while (res.next()){
            count_h++;
            count1ph = count1ph +res.getInt(5);count2ph = count2ph +res.getInt(7);count3ph = count3ph +res.getInt(9);
            count1pmoh = count1pmoh +res.getInt(6);count2pmoh = count2pmoh +res.getInt(8);count3pmoh = count3pmoh +res.getInt(10);
            if(res.getInt(5)+res.getInt(7)+res.getInt(9)>max_gh)
            {max_gh = res.getInt(5)+res.getInt(7)+res.getInt(9);}
            if(res.getInt(5)+res.getInt(7)+res.getInt(9)<min_gh)
            {min_gh = res.getInt(5)+res.getInt(7)+res.getInt(9);}
            if(res.getInt(6)+res.getInt(8)+res.getInt(10)>max_ghmo)
            {max_ghmo = res.getInt(6)+res.getInt(8)+res.getInt(10);}
            if(res.getInt(6)+res.getInt(8)+res.getInt(10)<min_ghmo)
            {min_ghmo = res.getInt(6)+res.getInt(8)+res.getInt(10);}
        }
        ResultSet res1 = searchH(null, command, date, null);
        while (res1.next()){
            count_e++;
            count1pe = count1pe +res1.getInt(6);count2pe = count2pe +res1.getInt(8);count3pe = count3pe +res1.getInt(10);
            count1pmoe = count1pmoe +res1.getInt(5);count2pmoe= count2pmoe +res1.getInt(7);count3pmoe = count3pmoe +res1.getInt(9);
            if(res1.getInt(6)+res1.getInt(8)+res1.getInt(10)>max_ge)
            {max_ge = res1.getInt(6)+res1.getInt(8)+res1.getInt(10);}
            if(res1.getInt(5)+res1.getInt(7)+res1.getInt(9)<min_ge)
            {min_ge = res1.getInt(5)+res1.getInt(7)+res1.getInt(9);}
            if(res1.getInt(6)+res1.getInt(8)+res1.getInt(10)>max_gemo)
            {max_gemo = res1.getInt(6)+res1.getInt(8)+res1.getInt(10);}
            if(res1.getInt(5)+res1.getInt(7)+res1.getInt(9)<min_gemo)
            {min_gemo = res1.getInt(5)+res1.getInt(7)+res1.getInt(9);}
        }
         if(count_h ==0){count_h=1;}if(count_e ==0){count_e=1;}
        return new Static((count1ph+count2ph+count3ph)/count_h, (count1pe+count2pe+count3pe)/count_e, min_gh, min_ge,
                max_gh, max_ge, (count1pmoh+count2pmoh+count2pmoh)/count_h, (count1pmoe+count2pmoe+count3pmoe)/count_e,
                min_ge, min_gemo, max_ge, max_gemo);
    }
    public void df(String command) throws SQLException {
        int count1ph = 0, count2ph = 0, count3ph = 0;
        int count1pmoh = 0, count2pmoh = 0, count3pmoh = 0;
        int count1pe = 0, count2pe = 0, count3pe = 0;
        int count1pmoe = 0, count2pmoe = 0, count3pmoe = 0;
        int max_gh = 0, max_ge = 0,max_ghmo = 0, max_gemo = 0;
        int min_gh = 20;int min_ge = 20, min_ghmo = 20, min_gemo = 20;
        int a = 10, b = 5;
        ResultSet res = searchA(b,command, null);
        while (res.next()){
            count1ph = count1ph +res.getInt(5);count2ph = count2ph +res.getInt(7);count3ph = count3ph +res.getInt(9);
            count1pmoh = count1pmoh +res.getInt(6);count2pmoh = count2pmoh +res.getInt(8);count3pmoh = count3pmoh +res.getInt(10);
            if(res.getInt(5)+res.getInt(7)+res.getInt(9)>max_gh)
            {max_gh = res.getInt(5)+res.getInt(7)+res.getInt(9);}
            if(res.getInt(5)+res.getInt(7)+res.getInt(9)<min_gh)
            {min_gh = res.getInt(5)+res.getInt(7)+res.getInt(9);}
            if(res.getInt(6)+res.getInt(8)+res.getInt(10)>max_ghmo)
            {max_ghmo = res.getInt(6)+res.getInt(8)+res.getInt(10);}
            if(res.getInt(6)+res.getInt(8)+res.getInt(10)<min_ghmo)
            {min_ghmo = res.getInt(6)+res.getInt(8)+res.getInt(10);}
        }
        ResultSet res1 = searchA(b,null, command);
        while (res1.next()){
            count1pe = count1pe +res1.getInt(6);count2pe = count2pe +res1.getInt(8);count3pe = count3pe +res1.getInt(10);
            count1pmoe = count1pmoe +res1.getInt(5);count2pmoe= count2pmoe +res1.getInt(7);count3pmoe = count3pmoe +res1.getInt(9);
            if(res1.getInt(6)+res1.getInt(8)+res1.getInt(10)>max_ge)
            {max_ge = res1.getInt(6)+res1.getInt(8)+res1.getInt(10);}
            if(res1.getInt(5)+res1.getInt(7)+res1.getInt(9)<min_ge)
            {min_ge = res1.getInt(5)+res1.getInt(7)+res1.getInt(9);}
            if(res1.getInt(6)+res1.getInt(8)+res1.getInt(10)>max_gemo)
            {max_gemo = res1.getInt(6)+res1.getInt(8)+res1.getInt(10);}
            if(res1.getInt(5)+res1.getInt(7)+res1.getInt(9)<min_gemo)
            {min_gemo = res1.getInt(5)+res1.getInt(7)+res1.getInt(9);}
        }
        statics_command.put(command, new Static((count1ph+count2ph+count3ph)/b, (count1pe+count2pe+count3pe)/b, min_gh, min_ge,
                max_gh, max_ge, (count1pmoh+count2pmoh+count2pmoh)/b, (count1pmoe+count2pmoe+count3pmoe)/b, min_ge, min_gemo, max_ge, max_gemo));
    }
    @Override
    public void statisticOneComand(String c) {
        int gh = 0, ge = 0, min_gh = 20, min_ge = 20, max_gh = 0, max_ge = 0, gh1 = 0, ge1 = 0, min_gh1 = 20, min_ge1 = 20, max_gh1 = 0, max_ge1 = 0, home = 0, exit = 0;

        for (Match m:allmatches.values()){
            if (m.c1().equals(c)){home++;
                int a = m.c1p1()+m.c1p2()+m.c1p3();
                int b = m.c2p1()+m.c2p2()+m.c2p3();
                gh=gh+a;gh1=gh1+b;
                if (a <= min_gh){ min_gh = a;}
                if (a >= max_gh){ max_gh = a;}
                if (b <= min_gh1){ min_gh1 = b;}
                if (b >= max_gh1){ max_gh1 = b;}}

            if (m.c2().equals(c)){exit++;
                int a = m.c1p1()+m.c1p2()+m.c1p3();
                int b = m.c2p1()+m.c2p2()+m.c2p3();
                ge=ge+b;ge1=ge1+a;
                if (b <= min_ge){ min_ge = b;}
                if (b >= max_ge){ max_ge = b;}
                if (a <= min_ge1){ min_ge1 = a;}
                if (a >= max_ge1){ max_ge1 = a;}}
        }
        static_comand.put(c, new Static(gh/home, ge/exit, min_gh, min_ge, max_gh, max_ge,
                gh1/home, ge1/exit, min_gh1, min_ge1, max_gh1, max_ge1));
    }

    //преобразование текста из БД в мапу
    public void dsdsds(String str) throws IOException {
        String[] s1 = str.split("Метод");
        for (int i = 1;i < s1.length;i++){
            String met = "Метод" + s1[i].substring(0,1);
            BestROI1 tb115 =  brk(s1[i].substring(s1[i].indexOf("tb115"), s1[i].indexOf("tb125")));
            BestROI1 tb125 =  brk(s1[i].substring(s1[i].indexOf("tb125") , s1[i].indexOf("tb135")));
            BestROI1 tb135 =  brk(s1[i].substring(s1[i].indexOf("tb135") , s1[i].indexOf("tb145")));
            BestROI1 tb145 =  brk(s1[i].substring(s1[i].indexOf("tb145"), s1[i].indexOf("tm125")));
            BestROI1 tm125 =  brk(s1[i].substring(s1[i].indexOf("tm125") , s1[i].indexOf("tm135")));
            BestROI1 tm135 =  brk(s1[i].substring(s1[i].indexOf("tm135") , s1[i].indexOf("tm145")));
            BestROI1 tm145 =  brk(s1[i].substring(s1[i].indexOf("tm145") , s1[i].indexOf("tb215")));
            BestROI1 tb215 =  brk(s1[i].substring(s1[i].indexOf("tb215") , s1[i].indexOf("tb225")));
            BestROI1 tb225 =  brk(s1[i].substring(s1[i].indexOf("tb225"), s1[i].indexOf("tb235")));
            BestROI1 tb235 =  brk(s1[i].substring(s1[i].indexOf("tb235") , s1[i].indexOf("tb245")));
            BestROI1 tb245 =  brk(s1[i].substring(s1[i].indexOf("tb245"), s1[i].indexOf("tm225")));
            BestROI1 tm225 =  brk(s1[i].substring(s1[i].indexOf("tm225"), s1[i].indexOf("tm235")));
            BestROI1 tm235 =  brk(s1[i].substring(s1[i].indexOf("tm235"), s1[i].indexOf("tm245")));
            BestROI1 tm245 =  brk(s1[i].substring(s1[i].indexOf("tm245"), s1[i].indexOf("f115"))); BestROI1 f115 = null;
            if (!s1[i].substring(s1[i].indexOf("f115="), s1[i].indexOf(", f215")).equals("null")) {
                f115 = brk(s1[i].substring(s1[i].indexOf("f115"), s1[i].indexOf("f215")));}
            BestROI1 f215 =   brk(s1[i].substring(s1[i].indexOf("f215"), s1[i].indexOf("f11=")));
            BestROI1 f11  =   brk(s1[i].substring(s1[i].indexOf("f11="), s1[i].indexOf("f21="))); BestROI1 f21 = null;
            BestROI1 tb55  =  brk(s1[i].substring(s1[i].indexOf("tb55"), s1[i].indexOf("tm55")));
            BestROI1 tm55  =  brk(s1[i].substring(s1[i].indexOf("tm55"), s1[i].indexOf("tb65")));
            BestROI1 tb65  =  brk(s1[i].substring(s1[i].indexOf("tb65"), s1[i].indexOf("tm65")));
            BestROI1 tm65  =  brk(s1[i].substring(s1[i].indexOf("tm65") , s1[i].indexOf("tb45")));
            BestROI1 tb45  =  brk(s1[i].substring(s1[i].indexOf("tb45"), s1[i].indexOf("tm45")));
            BestROI1 tm45  =  brk(s1[i].substring(s1[i].indexOf("tm45") , s1[i].indexOf("]]") + 1) + ",");
            m_br.put(met,new BROI1( tb115, tb125, tb135, tb145, tm125, tm135, tm145, tb215, tb225, tb235, tb245, tm225, tm235, tm245, f115, f215,
                    f11, f21, tb55, tm55, tb65, tm65, tb45, tm45));
        }
        /*System.out.println(m_br);*/
    }
    public void dsdsds1(String str) throws IOException {

        BestROI1 f115 =  brk(str.substring(str.indexOf("Ф15"), str.indexOf("Ф25")));
        BestROI1 f215  =  brk(str.substring(str.indexOf("Ф25") , str.indexOf("]}") + 1) + ",");

        m_br1.put("Ф1(+1,5)",f115);m_br1.put("Ф2(+1,5)",f215);

    }
    public void dsdsds2(String str) throws IOException {

        String[] s1 = str.split("Метод");
        Set<String> ret = new HashSet<>();
        for (int i = 1;i < s1.length;i++){
            ret.add("Метод" + s1[i].substring(0,1));}
        List<String> list = new ArrayList<>(List.copyOf(ret));
        for (int i = 0;i < list.size();i++){
            String[] s2 = str.split(list.get(i));
            BestROI1 br1 = new BestROI1(0,0,0,0);BestROI1 br2 = new BestROI1(0,0,0,0);
            BestROI1 br3 = new BestROI1(0,0,0,0);BestROI1 br4 = new BestROI1(0,0,0,0);
            BestROI1 br5 = new BestROI1(0,0,0,0);BestROI1 br6 = new BestROI1(0,0,0,0);
            BestROI1 br7 = new BestROI1(0,0,0,0);BestROI1 br8 = new BestROI1(0,0,0,0);
            for (int k = 0;k<s2.length;k++) {
                int a = 0;
                if(s2[k].length()>10){
                if (s2[k].length()>63){a = 63;} else if (s2[k].length() < 58){a=51;} else {a=58;}
                   /* System.out.println(list.get(i));System.out.println(s2[k].substring(0,8));System.out.println(s2[k].length());System.out.println(s2[k].substring(8,a));*/
                if (s2[k].substring(0,8).contains(stav.get(0))){br3 = brk1(s2[k].substring(8,a));}
                if (s2[k].substring(0,8).contains(stav.get(1))){br4 = brk1(s2[k].substring(8,a));}
                if (s2[k].substring(0,8).contains(stav.get(2))){br5 = brk1(s2[k].substring(8,a));}
                if (s2[k].substring(0,8).contains(stav.get(3))){br6 = brk1(s2[k].substring(8,a));}
                if (s2[k].substring(0,8).contains(stav.get(4))){br7 = brk1(s2[k].substring(8,a));}
                if (s2[k].substring(0,8).contains(stav.get(5))){br8 = brk1(s2[k].substring(8,a));}}
            }mm1.put(list.get(i),new BROI2(br1,br2,br3,br4,br5,br6,br7,br8));
        }



    }
    /* public void dsdsds2(String s1, String liga) throws IOException {

             BestROI tb115 =  brk1(s1.substring(s1.indexOf("tb115"), s1.indexOf("tb125")));
             BestROI tb125 =  brk1(s1.substring(s1.indexOf("tb125") , s1.indexOf("tb135")));
             BestROI tb135 =  brk1(s1.substring(s1.indexOf("tb135") , s1.indexOf("tb145")));
             BestROI tb145 =  brk1(s1.substring(s1.indexOf("tb145"), s1.indexOf("tm125")));
             BestROI tm125 =  brk1(s1.substring(s1.indexOf("tm125") , s1.indexOf("tm135")));
             BestROI tm135 =  brk1(s1.substring(s1.indexOf("tm135") , s1.indexOf("tm145")));
             BestROI tm145 =  brk1(s1.substring(s1.indexOf("tm145") , s1.indexOf("tb215")));
             BestROI tb215 =  brk1(s1.substring(s1.indexOf("tb215") , s1.indexOf("tb225")));
             BestROI tb225 =  brk1(s1.substring(s1.indexOf("tb225"), s1.indexOf("tb235")));
             BestROI tb235 =  brk1(s1.substring(s1.indexOf("tb235") , s1.indexOf("tb245")));
             BestROI tb245 =  brk1(s1.substring(s1.indexOf("tb245"), s1.indexOf("tm225")));
             BestROI tm225 =  brk1(s1.substring(s1.indexOf("tm225"), s1.indexOf("tm235")));
             BestROI tm235 =  brk1(s1.substring(s1.indexOf("tm235"), s1.indexOf("tm245")));
             BestROI tm245 =  brk1(s1.substring(s1.indexOf("tm245"), s1.indexOf("f115"))); BestROI f115 = null;
             if (!s1.substring(s1.indexOf("f115="), s1.indexOf(", f215")).equals("null")) {
             f115 = brk1(s1.substring(s1.indexOf("f115"), s1.indexOf("f215")));}
             BestROI f215 =  brk1(s1.substring(s1.indexOf("f215"), s1.indexOf("f11=")));
             BestROI f11  =  brk1(s1.substring(s1.indexOf("f11="), s1.indexOf("f21="))); BestROI f21 = null;
             BestROI tb55  =  brk1(s1.substring(s1.indexOf("tb55"), s1.indexOf("tm55")));
             BestROI tm55  =  brk1(s1.substring(s1.indexOf("tm55"), s1.indexOf("tb65")));
             BestROI tb65  =  brk1(s1.substring(s1.indexOf("tb65"), s1.indexOf("tm65")));
             BestROI tm65  =  brk1(s1.substring(s1.indexOf("tm65") , s1.indexOf("tb45")));
             BestROI tb45  =  brk1(s1.substring(s1.indexOf("tb45"), s1.indexOf("tm45")));
             BestROI tm45  =  brk1(s1.substring(s1.indexOf("tm45") , s1.indexOf("]]") + 1) + ",");
             map.put(liga,new BROI( tb115, tb125, tb135, tb145, tm125, tm135, tm145, tb215, tb225, tb235, tb245, tm225, tm235, tm245, f115, f215,
                     f11, f21, tb55, tm55, tb65, tm65, tb45, tm45));

         *//*System.out.println(m_br);*//*
    }*/
    public BestROI1 brk1(String str){
        float ROI = 0; int win = 0; int lose = 0; int back = 0;
        ROI = Float.parseFloat(str.substring(str.indexOf("ROI=") +4, str.indexOf(", win")));
        win = Integer.parseInt(str.substring(str.indexOf("win=") +4, str.indexOf(", lose")));
        lose = Integer.parseInt(str.substring(str.indexOf("lose=")+5, str.indexOf(", ba")));

        return new BestROI1(ROI,win,lose,back);
    }
    public BestROI1 brk(String str){
        float ROI = 0; int win = 0; int lose = 0; int back = 0;
        ROI = Float.parseFloat(str.substring(str.indexOf("ROI=") +4, str.indexOf(", win")));
        win = Integer.parseInt(str.substring(str.indexOf("win=") +4, str.indexOf(", lose")));
        lose = Integer.parseInt(str.substring(str.indexOf("lose=")+5, str.indexOf(", back")));
        back = Integer.parseInt(str.substring(str.indexOf("back=")+5 , str.indexOf("],")));
        return new BestROI1(ROI,win,lose,back);
    }
   /* public BestROI brk1(String str){
        float ROI = 0; int win = 0; int lose = 0; int back = 0;String met = null;
        met = str.substring(str.indexOf("metod=") +6, str.indexOf(", ROI"));
        ROI = Float.parseFloat(str.substring(str.indexOf("ROI=") +4, str.indexOf(", win")));
        win = Integer.parseInt(str.substring(str.indexOf("win=") +4, str.indexOf(", lose")));
        lose = Integer.parseInt(str.substring(str.indexOf("lose=")+5, str.indexOf(", back")));
        back = Integer.parseInt(str.substring(str.indexOf("back=")+5 , str.indexOf("],")));
        return new BestROI(met,ROI,win,lose,back);
    }*/

    // ====== ДВИЖОК: 4 стратегии (Март, Заслон, Качели, Трендовая) ======
    public static final double ST_BASE_STAVKA = 1.00;
    public static final int ST_SERIA = 3;

    /** Сезон, к которому относится дата: сентябрь — август. */
    public String sezonDaty(LocalDate d) {
        int g = d.getMonthValue() >= 9 ? d.getYear() : d.getYear() - 1;
        return g + "/" + (g + 1);
    }

    /** Стартовый год текущего сезона. */
    public int tekushiySezon() {
        LocalDate seg = LocalDate.now();
        return seg.getMonthValue() >= 9 ? seg.getYear() : seg.getYear() - 1;
    }

    /**
     * Прогоняет все стратегии по текущему и прошлому сезонам.
     * Возвращает список результатов: по каждой стратегии x режим x сезон.
     */
    public List<StratResult> strategii(String liga) {
        allmatches_from_base_with_stat.clear();
        getAllMatchFromBaseWithSat(liga);

        Map<String, List<MatchWithStat>> poKomandam = new TreeMap<>();
        for (MatchWithStat m : allmatches_from_base_with_stat.values()) {
            poKomandam.computeIfAbsent(m.c1(), k -> new ArrayList<>()).add(m);
            poKomandam.computeIfAbsent(m.c2(), k -> new ArrayList<>()).add(m);
        }
        for (List<MatchWithStat> l : poKomandam.values()) {
            l.sort(Comparator.comparing(m -> m.date().toLocalDate()));
        }

        // сезоны берём по фактическим данным (в БД кэфы могут быть только за один сезон)
        TreeSet<Integer> gody = new TreeSet<>();
        for (MatchWithStat m : allmatches_from_base_with_stat.values()) {
            LocalDate d = m.date().toLocalDate();
            gody.add(d.getMonthValue() >= 9 ? d.getYear() : d.getYear() - 1);
        }
        List<Integer> poslednie = new ArrayList<>(gody);
        Collections.reverse(poslednie);
        List<int[]> sezony = new ArrayList<>();
        for (int i = 0; i < Math.min(2, poslednie.size()); i++) {
            int g = poslednie.get(i);
            sezony.add(new int[]{g, g + 1});
        }
        Collections.reverse(sezony);

        List<StratResult> vse = new ArrayList<>();
        for (int[] sz : sezony) {
            String sezonLabel = sz[0] + "/" + sz[1];
            LocalDate sezN = LocalDate.of(sz[0], 9, 1);
            LocalDate sezK = LocalDate.of(sz[1], 8, 31);

            Map<String, List<StratResult>> poStrategiyam = new LinkedHashMap<>();
            for (Map.Entry<String, List<MatchWithStat>> entry : poKomandam.entrySet()) {
                String team = entry.getKey();
                List<MatchWithStat> sezMatches = new ArrayList<>();
                for (MatchWithStat m : entry.getValue()) {
                    LocalDate d = m.date().toLocalDate();
                    if (!d.isBefore(sezN) && !d.isAfter(sezK)) {
                        sezMatches.add(m);
                    }
                }
                if (sezMatches.isEmpty()) continue;

                martSim(sezMatches, team, false, poStrategiyam);
                martSim(sezMatches, team, true, poStrategiyam);
                zaslonSim(sezMatches, team, false, poStrategiyam);
                zaslonSim(sezMatches, team, true, poStrategiyam);
                kacheliSim(sezMatches, team, false, poStrategiyam);
                kacheliSim(sezMatches, team, true, poStrategiyam);
                trendSim(sezMatches, team, false, poStrategiyam);
                trendSim(sezMatches, team, true, poStrategiyam);
            }

            // склеиваем результаты команд в один итог по стратегии
            for (Map.Entry<String, List<StratResult>> e : poStrategiyam.entrySet()) {
                vse.add(sleit(e.getKey(), e.getValue(), sezonLabel));
            }
        }
        return vse;
    }

    /** Склеивает результаты по командам в один итог стратегии за сезон. */
    private StratResult sleit(String strategiya, List<StratResult> list, String sezon) {
        int s = 0, w = 0, l = 0, sh = 0;
        double st = 0, p = 0, mxS = 0, mxDD = 0;
        for (StratResult r : list) {
            s += r.stavok(); w += r.vyigryshey(); l += r.progryshey();
            st += r.oborot(); p += r.pribyl();
            mxS = Math.max(mxS, r.maxStavka());
            sh = Math.max(sh, r.maxShag());
            mxDD = Math.min(mxDD, r.prosadka());
        }
        double roi = st > 0 ? p * 100 / st : 0;
        return new StratResult(strategiya, list.get(0).rezhim(), sezon, s, w, l, st, p, roi, mxS, sh, mxDD);
    }

    /** Итоговая строка стратегии для таблицы сравнения. */
    public String[] strokaStrategii(StratResult r) {
        return new String[]{
            r.strategia(), r.rezhim(), r.sezon(),
            String.valueOf(r.stavok()),
            String.valueOf(r.vyigryshey()),
            String.valueOf(r.progryshey()),
            String.format("%.0f", r.procentVyigryshey()) + "%",
            String.format("%.1f", r.oborot()),
            String.format("%+.1f", r.pribyl()),
            String.format("%+.1f", r.roi()) + "%",
            String.format("%.2f", r.dohodnostNaStavku()),
            String.format("%.0f", r.maxStavka()),
            String.valueOf(r.maxShag()),
            String.format("%+.1f", r.prosadka()),
            String.format("%.0f", r.nuzhnyBank())
        };
    }

    public String Март(String liga) {
        List<StratResult> vse = strategii(liga);

        StringBuilder sb = new StringBuilder();
        sb.append("═════════════════════════════════════════════════════════════════════\n");
        sb.append("  МЕТОД «МАРТ» + СТРАТЕГИИ   |   Лига: ").append(liga).append("\n");
        sb.append("  Базовая ставка ").append(ST_BASE_STAVKA).append(" у.е.")
          .append(", серия для сигнала = ").append(ST_SERIA).append(" матча\n");
        sb.append("═════════════════════════════════════════════════════════════════════\n");

        sb.append(String.format("%n  %-12s %-12s %-11s %5s %4s %4s %5s %9s %9s %8s %8s %9s %5s %9s%n",
                "СТРАТЕГИЯ", "РЕЖИМ", "СЕЗОН", "став.", "В", "П", "%В", "оборот", "прибыль", "ROI",
                "ср/став", "макс.ст", "шаг", "просадка"));
        sb.append("  ─────────────────────────────────────────────────────────────────────────────\n");

        String lastSezon = null;
        for (StratResult r : vse) {
            if (!r.sezon().equals(lastSezon)) {
                lastSezon = r.sezon();
                sb.append("\n  Сезон ").append(lastSezon).append("\n");
            }
            String flag = (r.roi() > 5 && r.stavok() > 20) ? " ★" : (r.roi() < 0 ? "  " : "  ");
            sb.append(String.format("  %-12s %-12s %-11s %5d %4d %4d %5.0f%% %9.1f %+9.1f %+7.1f%% %8.2f %9.0f %5d %+9.1f%s%n",
                    r.strategia(), r.rezhim(), r.sezon(), r.stavok(), r.vyigryshey(), r.progryshey(),
                    r.procentVyigryshey(), r.oborot(), r.pribyl(), r.roi(), r.dohodnostNaStavku(),
                    r.maxStavka(), r.maxShag(), r.prosadka(), flag));
        }

        // вывод о целесообразности — по последнему сезону, где есть данные
        String posl = null;
        for (StratResult r : vse) if (posl == null || r.sezon().compareTo(posl) > 0) posl = r.sezon();
        sb.append("\n  ЦЕЛЕСООБРАЗНОСТЬ (сезон ").append(posl).append("):\n");
        for (StratResult r : vse) {
            if (!r.sezon().equals(posl)) continue;
            String verdict;
            if (r.stavok() < 20) verdict = "мало данных";
            else if (r.roi() > 10) verdict = "ВЫГОДНО";
            else if (r.roi() > 0) verdict = "на грани";
            else verdict = "убыточно";
            sb.append(String.format("    %-12s %-12s : ROI %+6.1f%%, банк ~%.0f у.е., макс.просадка %+.1f, восст. %+.2f → %s%n",
                    r.strategia(), r.rezhim(), r.roi(), r.nuzhnyBank(), r.prosadka(),
                    r.recoveryFactor(), verdict));
        }
        if (vse.isEmpty()) {
            sb.append("    нет данных: в базе отсутствуют коэффициенты для расчёта ставок\n");
        }
        sb.append("\n  Примечание: рынок — фора +1.5 (покрыта кэфами в БД).\n");
        sb.append("  Мартингейл рассчитан так, чтобы отыграть серию и получить +")
          .append(ST_BASE_STAVKA).append(" у.е. прибыли.\n");
        sb.append("\n═════════════════════════════════════════════════════════════════════\n");

        String text = sb.toString();
        System.out.println(text);
        return text;
    }

    /** Заполняет таблицу сравнения стратегий в GridPane. */
    public void stratTable(GridPane gp, String liga) {
        gp.getChildren().clear();
        String[] headers = {"Стратегия", "Режим", "Сезон", "Ставок", "Выигр.", "Проигр.", "% выигр.",
                "Оборот", "Прибыль", "ROI", "Дох./ставку", "Макс.ставка", "Макс.шаг",
                "Просадка", "Нужен банк"};
        int row = 0;
        for (int c = 0; c < headers.length; c++) {
            Text t = new Text(headers[c]);
            t.setStyle("-fx-font-weight: bold");
            gp.add(t, c, row);
        }
        row++;
        for (StratResult r : strategii(liga)) {
            String[] vals = strokaStrategii(r);
            for (int c = 0; c < vals.length; c++) {
                Text t = new Text(vals[c]);
                if (c == 9) {
                    if (r.roi() > 10) t.setFill(Color.GREEN);
                    else if (r.roi() > 0) t.setFill(Color.AQUA);
                    else if (r.roi() < -5) t.setFill(Color.RED);
                }
                gp.add(t, c, row);
            }
            row++;
        }
    }

    // ---- Симуляции ----
    // Порядок в каждом матче: сначала разыгрываем активную ставку (она поставлена
    // по сигналу из ПРОШЛОГО матча), и только потом пересчитываем серию/сигнал.

    /** МАРТ: серия из 3 одинаковых результатов -> ставка на продолжение серии (фора +1.5). */
    private void martSim(List<MatchWithStat> ms, String team, boolean mart,
                         Map<String, List<StratResult>> out) {
        String streak = null;   // текущая серия "W"/"L"
        int len = 0;
        String dir = null;      // направление серии на момент сигнала
        double stake = ST_BASE_STAVKA, lost = 0;
        int shag = 1;
        StAcc acc = new StAcc();

        for (MatchWithStat m : ms) {
            // 1) разыгрываем активную ставку
            if (dir != null && m.kof() != null) {
                boolean home = m.c1().equals(team);
                Double koef;
                if (dir.equals("W")) {
                    koef = home ? m.kof().f115() : m.kof().f215();   // на команду
                } else {
                    koef = home ? m.kof().f215() : m.kof().f115();   // на соперника
                }
                if (koef != null && koef > 1) {
                    boolean onHome = dir.equals("W") ? home : !home;
                    boolean won = raznica(m) * (onHome ? 1 : -1) > -1.5;
                    double bet = mart ? stake : ST_BASE_STAVKA;
                    acc.add(bet, won ? bet * (koef - 1) : -bet, won ? "W" : "L", shag);
                    if (won) {
                        dir = null; stake = ST_BASE_STAVKA; lost = 0; shag = 1;
                    } else if (mart) {
                        lost += stake; shag++;
                        stake = Math.ceil((lost + ST_BASE_STAVKA) / (koef - 1) * 100) / 100.0;
                    } else {
                        dir = null; shag = 1;
                    }
                }
            }

            // 2) обновляем серию
            String r = rezultat(m, team);
            if (r == null || r.equals("D")) {
                streak = null; len = 0;
            } else if (r.equals(streak)) {
                len++;
            } else {
                streak = r; len = 1;
            }

            // 3) новый сигнал
            if (dir == null && len >= ST_SERIA) {
                dir = streak; stake = ST_BASE_STAVKA; lost = 0; shag = 1;
            }
        }
        add(out, "Март", mart, acc);
    }

    /** ЗАСЛОН: 3 поражения подряд -> ставим на то, что команда перестанет проигрывать (фора +1.5 на неё). */
    private void zaslonSim(List<MatchWithStat> ms, String team, boolean mart,
                           Map<String, List<StratResult>> out) {
        int len = 0;
        String dir = null;
        double stake = ST_BASE_STAVKA, lost = 0;
        int shag = 1;
        StAcc acc = new StAcc();

        for (MatchWithStat m : ms) {
            if (dir != null && m.kof() != null) {
                boolean home = m.c1().equals(team);
                Double koef = home ? m.kof().f115() : m.kof().f215();
                if (koef != null && koef > 1) {
                    boolean won = raznica(m) * (home ? 1 : -1) > -1.5;
                    double bet = mart ? stake : ST_BASE_STAVKA;
                    acc.add(bet, won ? bet * (koef - 1) : -bet, won ? "W" : "L", shag);
                    if (won) { dir = null; stake = ST_BASE_STAVKA; lost = 0; shag = 1; }
                    else if (mart) {
                        lost += stake; shag++;
                        stake = Math.ceil((lost + ST_BASE_STAVKA) / (koef - 1) * 100) / 100.0;
                    } else { dir = null; shag = 1; }
                }
            }

            String r = rezultat(m, team);
            if ("L".equals(r)) len++;
            else len = 0;

            if (dir == null && len >= ST_SERIA) {
                dir = "L"; stake = ST_BASE_STAVKA; lost = 0; shag = 1;
            }
        }
        add(out, "Заслон", mart, acc);
    }

    /** КАЧЕЛИ: 3 победы подряд -> ставим против команды (фора +1.5 на соперника). */
    private void kacheliSim(List<MatchWithStat> ms, String team, boolean mart,
                            Map<String, List<StratResult>> out) {
        int len = 0;
        String dir = null;
        double stake = ST_BASE_STAVKA, lost = 0;
        int shag = 1;
        StAcc acc = new StAcc();

        for (MatchWithStat m : ms) {
            if (dir != null && m.kof() != null) {
                boolean home = m.c1().equals(team);
                Double koef = home ? m.kof().f215() : m.kof().f115();   // на соперника
                if (koef != null && koef > 1) {
                    boolean onHome = !home;
                    boolean won = raznica(m) * (onHome ? 1 : -1) > -1.5;
                    double bet = mart ? stake : ST_BASE_STAVKA;
                    acc.add(bet, won ? bet * (koef - 1) : -bet, won ? "W" : "L", shag);
                    if (won) { dir = null; stake = ST_BASE_STAVKA; lost = 0; shag = 1; }
                    else if (mart) {
                        lost += stake; shag++;
                        stake = Math.ceil((lost + ST_BASE_STAVKA) / (koef - 1) * 100) / 100.0;
                    } else { dir = null; shag = 1; }
                }
            }

            String r = rezultat(m, team);
            if ("W".equals(r)) len++;
            else len = 0;

            if (dir == null && len >= ST_SERIA) {
                dir = "W"; stake = ST_BASE_STAVKA; lost = 0; shag = 1;
            }
        }
        add(out, "Качели", mart, acc);
    }

    /**
     * ТРЕНДОВАЯ: 4 победы из 5 последних -> ставим на команду (фора +1.5);
     * 4 поражения из 5 -> ставим на соперника (фора +1.5).
     */
    private void trendSim(List<MatchWithStat> ms, String team, boolean mart,
                          Map<String, List<StratResult>> out) {
        Deque<String> last5 = new ArrayDeque<>();
        String dir = null;
        double stake = ST_BASE_STAVKA, lost = 0;
        int shag = 1;
        StAcc acc = new StAcc();

        for (MatchWithStat m : ms) {
            if (dir != null && m.kof() != null) {
                boolean home = m.c1().equals(team);
                Double koef; boolean onHome;
                if (dir.equals("W")) {
                    koef = home ? m.kof().f115() : m.kof().f215();
                    onHome = home;
                } else {
                    koef = home ? m.kof().f215() : m.kof().f115();
                    onHome = !home;
                }
                if (koef != null && koef > 1) {
                    boolean won = raznica(m) * (onHome ? 1 : -1) > -1.5;
                    double bet = mart ? stake : ST_BASE_STAVKA;
                    acc.add(bet, won ? bet * (koef - 1) : -bet, won ? "W" : "L", shag);
                    if (won) { dir = null; stake = ST_BASE_STAVKA; lost = 0; shag = 1; }
                    else if (mart) {
                        lost += stake; shag++;
                        stake = Math.ceil((lost + ST_BASE_STAVKA) / (koef - 1) * 100) / 100.0;
                    } else { dir = null; shag = 1; }
                }
            }

            String r = rezultat(m, team);
            if (r == null) continue;
            last5.addLast(r);
            if (last5.size() > 5) last5.removeFirst();

            if (dir == null && last5.size() == 5) {
                int w = 0, l = 0;
                for (String s : last5) {
                    if (s.equals("W")) w++;
                    else if (s.equals("L")) l++;
                }
                if (w >= 4) { dir = "W"; stake = ST_BASE_STAVKA; lost = 0; shag = 1; }
                else if (l >= 4) { dir = "L"; stake = ST_BASE_STAVKA; lost = 0; shag = 1; }
            }
        }
        add(out, "Трендовая", mart, acc);
    }

    /** Разница шайб команды 1 минус команда 2 (с учётом овертайма). */
    private int raznica(MatchWithStat m) {
        int h = m.c1p1() + m.c1p2() + m.c1p3() + Math.max(m.c1p4(), 0);
        int a = m.c2p1() + m.c2p2() + m.c2p3() + Math.max(m.c2p4(), 0);
        return h - a;
    }

    private void add(Map<String, List<StratResult>> out, String strategiya, boolean mart, StAcc acc) {
        if (acc.bets == 0) return;
        String rezhim = mart ? "мартингейл" : "флэт";
        out.computeIfAbsent(strategiya + "|" + rezhim, k -> new ArrayList<>())
           .add(new StratResult(strategiya, rezhim, "",
                   acc.bets, acc.win, acc.lose, acc.staked, acc.profit, acc.roi(),
                   acc.maxStake, acc.maxStep, acc.maxDD));
    }

    // ---- Вспомогательные ----

    private String rezultat(MatchWithStat m, String comanda) {
        int nashi = m.c1p1() + m.c1p2() + m.c1p3() + Math.max(m.c1p4(), 0);
        int vragi = m.c2p1() + m.c2p2() + m.c2p3() + Math.max(m.c2p4(), 0);
        if (comanda.equals(m.c2())) { int t = nashi; nashi = vragi; vragi = t; }
        if (nashi > vragi) return "W";
        if (nashi < vragi) return "L";
        return "D";
    }

    /** Аккумулятор результатов одной стратегии. */
    static final class StAcc {
        int bets, win, lose, maxStep;
        double staked, profit, maxStake, peak, maxDD;

        void add(double stake, double profit, String res, int step) {
            bets++;
            staked += stake;
            this.profit += profit;
            if (stake > maxStake) maxStake = stake;
            if ("W".equals(res)) win++; else if ("L".equals(res)) lose++;
            if (step > maxStep) maxStep = step;
            if (this.profit > peak) peak = this.profit;
            double dd = this.profit - peak;
            if (dd < maxDD) maxDD = dd;
        }

        double roi() { return staked > 0 ? profit * 100 / staked : 0; }
    }


    // работа с таблицами статистики
    public void startR(GridPane gp) throws SQLException, IOException {
        System.out.println("Расчёт счёта");
        String liga = "";
        ObservableList<Node> observableList = gp.getChildren();
        for (int i = 0; i < observableList.size(); i++) {
            if (i % 4 == 0 && i != 0) {
                trt.put(i / 4, new Commands((ChoiceBox<String>) observableList.get(i - 3), (ChoiceBox<String>) observableList.get(i-2)));
            }
        }
       /* if (map.isEmpty()) {System.out.println(trt.get(1).c1().getValue());
            stat(searchLiga(trt.get(1).c1().getValue()));
        }*/
        getAllMatchFromBaseWithSat(searchLiga(trt.get(1).c1().getValue()));
        LocalDate ld = LocalDate.now();
        int k = 1;
        for (int i = 0; i < trt.size(); i++) {
            total_map.clear();
            String com1 = "";
            String com2 = "";


            if (trt.containsKey(i + 1)) {

                com1 = trt.get(i + 1).c1().getValue();
                com2 = trt.get(i + 1).c2().getValue();
                String v = com1 + "-" + com2;
                map_matches.put(k, v);
                Map<String, Total> total_map1 = new HashMap<>();
                if (com1 != null && com2 != null) {
                    for (String metod : metodlist) {
                        Total t = df4(com1, com2, Date.valueOf(ld), metod);
                        total_map.put(metod, t);
                        total_map1.put(metod, t);
                    }

                    int itb11 = (int) total_map.get(metodlist.get(0)).t1(); int itb21 = (int) total_map.get(metodlist.get(0)).t2();
                    int itb12 = (int) total_map.get(metodlist.get(1)).t1(); int itb22 = (int) total_map.get(metodlist.get(1)).t2();
                    int itb13 = (int) total_map.get(metodlist.get(2)).t1(); int itb23 = (int) total_map.get(metodlist.get(2)).t2();
                    int itb14 = (int) total_map.get(metodlist.get(3)).t1(); int itb24 = (int) total_map.get(metodlist.get(3)).t2();
                    int itb15 = (int) total_map.get(metodlist.get(4)).t1(); int itb25 = (int) total_map.get(metodlist.get(4)).t2();
                    int itb16 = (int) total_map.get(metodlist.get(5)).t1(); int itb26 = (int) total_map.get(metodlist.get(5)).t2();
                    int itb17 = (int) total_map.get(metodlist.get(6)).t1(); int itb27 = (int) total_map.get(metodlist.get(6)).t2();

                    int sch1 = 0;int count1 = 0;int sch2 = 0;int count2 = 0;
                    if (itb11 != 0){sch1 = sch1 + itb11;count1++;}if (itb12 != 0){sch1 = sch1 + itb12;count1++;}
                    if (itb13 != 0){sch1 = sch1 + itb13;count1++;}if (itb14 != 0){sch1 = sch1 + itb14;count1++;}
                    if (itb15 != 0){sch1 = sch1 + itb15;count1++;}if (itb16 != 0){sch1 = sch1 + itb16;count1++;}
                    if (itb17 != 0){sch1 = sch1 + itb17;count1++;}

                    if (itb21 != 0){sch2 = sch2 + itb21;count2++;}if (itb22 != 0){sch2 = sch2 + itb12;count2++;}
                    if (itb23 != 0){sch2 = sch2 + itb23;count2++;}if (itb24 != 0){sch2 = sch2 + itb24;count2++;}
                    if (itb25 != 0){sch2 = sch2 + itb25;count2++;}if (itb26 != 0){sch2 = sch2 + itb26;count2++;}
                    if (itb27 != 0){sch2 = sch2 + itb27;count2++;}
                    Text mt1 = new Text(""); Text mt2 = new Text(""); Text mt3 = new Text("");
                    Text mt4 = new Text(""); Text mt5 = new Text(""); Text mt6 = new Text("");Text mt7 = new Text("");
                    if(itb11 != 0 && itb21 !=0){mt1.setText(String.valueOf(itb11+itb21));}
                    if(itb12 != 0 && itb22 !=0){mt2.setText(String.valueOf(itb12+itb22));}
                    if(itb13 != 0 && itb23 !=0){mt3.setText(String.valueOf(itb13+itb23));}
                    if(itb14 != 0 && itb24 !=0){mt4.setText(String.valueOf(itb14+itb24));}
                    if(itb15 != 0 && itb25 !=0){mt5.setText(String.valueOf(itb15+itb25));}
                    if(itb16 != 0 && itb26 !=0){mt6.setText(String.valueOf(itb16+itb26));}
                    if(itb17 != 0 && itb27 !=0){mt7.setText(String.valueOf(itb17+itb27));}

                    if(count1 != 0){sch1 = sch1/count1;}  if(count2 != 0){sch2 = sch2/count2;}


                    Text t1 = new Text(String.valueOf(itb11));Text t2 = new Text(String.valueOf(itb12));Text t3 = new Text(String.valueOf(itb13));
                    Text t4 = new Text(String.valueOf(itb14));Text t5 = new Text(String.valueOf(itb15));Text t6 = new Text(String.valueOf(itb16));
                    Text t7 = new Text(String.valueOf(itb17));

                    Text t8 = new Text(String.valueOf(itb21));Text t9 = new Text(String.valueOf(itb22));Text t10 = new Text(String.valueOf(itb23));
                    Text t11 = new Text(String.valueOf(itb24));Text t12 = new Text(String.valueOf(itb25));Text t13 = new Text(String.valueOf(itb26));
                    Text t14 = new Text(String.valueOf(itb27));
                    Text t15 = new Text(String.valueOf(sch1));Text t16 = new Text(String.valueOf(sch2));


                    gp.add(t1, 4, i);
                    gp.add(t2, 5, i);
                    gp.add(t3, 6, i);
                    gp.add(t4, 7, i);
                    gp.add(t5, 8, i);
                    gp.add(t6, 9, i);
                    gp.add(t7, 10, i);
                    gp.add(t8, 11, i);
                    gp.add(t9, 12, i);
                    gp.add(t10, 13, i);
                    gp.add(t11, 14, i);
                    gp.add(t12, 15, i);
                    gp.add(t13, 16, i);
                    gp.add(t14, 17, i);
                    gp.add(mt1, 18, i);
                    gp.add(mt2, 19, i);
                    gp.add(mt3, 20, i);
                    gp.add(mt4, 21, i);
                    gp.add(mt5, 22, i);
                    gp.add(mt6, 23, i);
                    gp.add(mt7, 24, i);

                    gp.add(t15, 25, i);
                    gp.add(t16, 26, i);

                }  smt.put(k++, total_map1);
            }
        }

    }
    public void startR2(GridPane gp, String liga) throws SQLException, IOException {

        int l = 1;
        bestMetods(liga, true);

        dswe1(gp, l++,1, map.get(liga).tb115());
        dswe1(gp, l++,1, map.get(liga).tb125());
        dswe1(gp, l++,1, map.get(liga).tb135());
        dswe1(gp, l++,1, map.get(liga).tb145());
        dswe1(gp, l++,1, map.get(liga).tm125());
        dswe1(gp, l++,1, map.get(liga).tm135());
        dswe1(gp, l++,1, map.get(liga).tm145());

        dswe1(gp, l++,1, map.get(liga).tb215());
        dswe1(gp, l++,1, map.get(liga).tb225());
        dswe1(gp, l++,1, map.get(liga).tb235());
        dswe1(gp, l++,1, map.get(liga).tb245());
        dswe1(gp, l++,1, map.get(liga).tm225());
        dswe1(gp, l++,1, map.get(liga).tm235());
        dswe1(gp, l++,1, map.get(liga).tm245());

        dswe1(gp, l++,1, map.get(liga).tm55());
        dswe1(gp, l++,1, map.get(liga).tb55());
        dswe1(gp, l++,1, map.get(liga).tm65());
        dswe1(gp, l++,1, map.get(liga).tb65());
        dswe1(gp, l++,1, map.get(liga).tm45());
        dswe1(gp, l++,1, map.get(liga).tb45());

        dswe1(gp, l++,1, map.get(liga).f115());

        dswe1(gp, l, 1,  map.get(liga).f215());


    }
    public void startR1(GridPane gp, String liga) throws SQLException, IOException {
        int i = 1;
        int k = 0;

        stat(liga);

        for (String s : metodlist) {
            k++;
            int l = 0;
            Text t1 = new Text("Метод");
            Text t2 = new Text("Кол-во матчей");
            Text t3 = new Text("Побед");
            Text t4 = new Text("Прибыль");
            Text t5 = new Text("ROI");
            Text t6 = new Text("Поражений");
            gp.add(t1, l, i);
            gp.add(t2, l, i + 1);
            gp.add(t3, l, i + 2);
            gp.add(t4, l, i + 3);
            gp.add(t5, l, i + 4);
            gp.add(t6, l, i + 5);
            l++;
            dswe(gp, l++, i, m_br.get(s).tb115(), k);
            dswe(gp, l++, i, m_br.get(s).tb125(), k);
            dswe(gp, l++, i, m_br.get(s).tb135(), k);
            dswe(gp, l++, i, m_br.get(s).tb145(), k);
            dswe(gp, l++, i, m_br.get(s).tm125(), k);
            dswe(gp, l++, i, m_br.get(s).tm135(), k);
            dswe(gp, l++, i, m_br.get(s).tm145(), k);

            dswe(gp, l++, i, m_br.get(s).tb215(), k);
            dswe(gp, l++, i, m_br.get(s).tb225(), k);
            dswe(gp, l++, i, m_br.get(s).tb235(), k);
            dswe(gp, l++, i, m_br.get(s).tb245(), k);
            dswe(gp, l++, i, m_br.get(s).tm225(), k);
            dswe(gp, l++, i, m_br.get(s).tm235(), k);
            dswe(gp, l++, i, m_br.get(s).tm245(), k);

            dswe(gp, l++, i, m_br.get(s).tm55(), k);
            dswe(gp, l++, i, m_br.get(s).tb55(), k);
            dswe(gp, l++, i, m_br.get(s).tm65(), k);
            dswe(gp, l++, i, m_br.get(s).tb65(), k);
            dswe(gp, l++, i, m_br.get(s).tm45(), k);
            dswe(gp, l++, i, m_br.get(s).tb45(), k);

            dswe(gp, l++, i, m_br.get(s).f115(), k);

            dswe(gp, l, i, m_br.get(s).f215(), k);


            i = i + 6;

        }
    }
    public void startR3(GridPane gp) throws SQLException {

        Text t1 = new Text("Ф1(+1,5)");
        Text t2 = new Text("Ф2(+1,5)");
        gp.add(t1, 1, 0);
        gp.add(t2, 2, 0);
        int l = 1;
        Text t3 = new Text("Кол-во матчей");
        Text t4 = new Text("Побед");
        Text t5 = new Text("Прибыль");
        Text t6 = new Text("ROI");
        Text t7 = new Text("Поражений");
        for (Text text : Arrays.asList(t3, t4, t5, t6,t7)) {
            gp.add(text, 0, l++);
        }
        int i = 1;

        for (BestROI1 b: m_br1.values()){
            int a =1;
            Text t13 = new Text(String.valueOf(b.win()+b.lose()+b.back()));
            Text t14 = new Text(String.valueOf(b.win()));
            Text t15 = new Text(String.valueOf(b.ROI()));
            Text t16 = new Text(String.valueOf(b.ROI()/(b.win()+b.lose()+b.back())));
            Text t17 = new Text(String.valueOf(b.lose()));
            for (Text text : Arrays.asList(t13, t14, t15, t16,t17)) {
                gp.add(text, i, a++);
            }
            i++;
        }





    }
    private void dswe(GridPane gp, int l, int i, BestROI1 b, int k){
        Text t12 = new Text(String.valueOf(k));
        Text t22 = new Text(String.valueOf(b.win() + b.lose() + b.back()));
        Text t32 = new Text(String.valueOf(b.win()));
        Text t42 = new Text(String.valueOf(b.ROI()));
        Text t52 = new Text("");
        Text t62 = new Text(String.valueOf(b.lose()));
        if ((float)(b.win() + b.lose() + b.back())!=0){
            t52.setText(String.valueOf(b.ROI() * 100 / (b.win() + b.lose() + b.back())));
            if((float)(b.win()/(b.win() + b.lose() + b.back()))>0.7){t32.setStyle("-fx-background-color: #2ab22a");}
            else if ((float)(b.win()/(b.win() + b.lose() + b.back()))<0.3) {
                t32.setStyle("-fx-background-color: tomato");
            } else if ((float)(b.win()/(b.win() + b.lose() + b.back()))>0.4 && (b.win()/(b.win() + b.lose() + b.back()))<0.6) {
                t32.setStyle("-fx-background-color: #b7b955");
            }

            if(b.ROI() <-40  && (b.win() + b.lose() + b.back()) > 100){t42.setFill(Color.RED);}
            if(b.ROI() >10){t42.setFill(Color.AQUA);}
            if(b.ROI() >15 && (b.win() + b.lose() + b.back()) > 100){t42.setFill(Color.GREEN);}
            if(b.ROI() * 100 / (b.win() + b.lose() + b.back()) <-40  && (b.win() + b.lose() + b.back()) > 100){t52.setFill(Color.RED);}
            if(b.ROI() * 100 / (b.win() + b.lose() + b.back())>10){t52.setFill(Color.AQUA);}
            if(b.ROI() * 100 / (b.win() + b.lose() + b.back()) >15 && (b.win() + b.lose() + b.back()) > 100){t52.setFill(Color.GREEN);}}
        gp.add(t12,l, i);
        gp.add(t22,l, i + 1);
        gp.add(t32,l, i + 2);
        gp.add(t42,l, i + 3);
        gp.add(t52,l, i + 4);
        gp.add(t62,l, i + 5);
    }
    private void dswe1(GridPane gp, int l, int i, BestROI b){
        Text t12 = new Text(b.metod());
        Text t22 = new Text(String.valueOf(b.win() + b.lose() + b.back()));
        Text t32 = new Text(String.valueOf(b.win()));
        Text t42 = new Text(String.valueOf(b.ROI()));
        Text t52 = new Text(String.valueOf(b.ROI() * 100 / (b.win() + b.lose() + b.back())));
        Text t62 = new Text(String.valueOf(b.lose()));
        gp.add(t12,l, i++);
        gp.add(t22,l,  i++);
        gp.add(t32,l,  i++);
        gp.add(t42,l,  i++);
        gp.add(t52,l,  i++);
        gp.add(t62,l,  i);
    }

    //загрузка списка матчей для расчёта
    public void setStartGP(GridPane gp, Map<Integer,Matches> f, Text text){
        String liga = "";
        liga = searchLiga(f.get(1).c1());
        BufferedWriter output = null;
        try {
            File file = new File("C://temp//static.txt");
            output = new BufferedWriter(new FileWriter(file));
            output.write(liga);
        } catch (IOException e) {
            e.printStackTrace();
        } finally {
            if (output != null) {
                try {
                    output.close();
                } catch (IOException e) {
                    e.printStackTrace();
                }
            }
        }
        text.setText(liga);
        for(int i = 1;i <= f.size(); i++ ){
            ChoiceBox<String> cb = new ChoiceBox<>();ChoiceBox<String> cb1 = new ChoiceBox<>();

            setCommand(cb); setCommand(cb1);
            cb.setValue(f.get(i).c1());cb1.setValue(f.get(i).c2());
            Text td = new Text(f.get(i).date()); Text tt = new Text(f.get(i).time());
            gp.add(cb,0,i-1);
            gp.add(cb1,1,i-1);
            gp.add(td,2,i-1);
            gp.add(tt,3,i-1);
        }
    }
    public Map<Integer,Matches> setAutoMatches1(TextArea ta, DatePicker dp, int day){
        allmatches.clear();
        getAllMatchFromBase();
        Map<Integer,Matches> mathes = new HashMap<>();
        String[] strarr =  ta.getText().split("\n");
        String l = strarr[0].substring(0,4);
        int k = 1;
        if(dp != null) {
            for (int j = -1; j <= day; j++) {
                LocalDate locd = LocalDate.now();
                locd = locd.plusDays(j);
                String str_date = String.valueOf(locd).substring(8) + "." + String.valueOf(locd).substring(5,7) + ".";

                for (int i = 0; i < strarr.length; i++) {
                    if (strarr[i].contains(str_date)) {
                        String time = strarr[i].substring(7, 12);
                        mathes.put(k, new Matches(removeName(strarr[i + 2], l), removeName(strarr[i + 4], l), time, str_date.substring(0,5)));

                        k++;
                    }
                }
            }
        }
        return mathes;
    }
   /* public String setStr(String str) throws IOException {
        File file = new File("C://temp/" + str + ".txt");

        BufferedReader br = new BufferedReader(new FileReader(file));

        String str1;
        String str2 = null;

        while (true)
        {
            if ((str1 = br.readLine()) == null) break;
            str2 = str1;
        }
        return str2;
    }*/

    //загрузка данных с майскоре (счёт и коэф)
    public void newSetMatches1(TextArea ta) {

        allmatches.clear();
        getAllMatchFromBase();
        List<Integer> list = new ArrayList<>();
        String date = null, c1 = null, c2 = null;String time = null;
        String tot = null;
        int c1p1 = 0, c2p1 = 0, c1p2 = 0, c2p2 = 0, c1p3 = -1, c2p3 = -1, c1p4 = -1, c2p4 = -1;
        String[] strarr = ta.getText().split("\n");
        String l = strarr[0].substring(0,4);
        int year = 0;
        for (int i = 0; i < strarr.length; i++) {
            if (strarr[i].length() > 5) {
                if (strarr[i].substring(0, 4).matches("[-+]?\\d+")) {

                    year = Integer.parseInt(strarr[i].substring(0, 4));
                }
            }
        }
        for (int i = 0; i < strarr.length; i++) {
            if (strarr[i].length() > 3) {

                if (strarr[i].substring(0, 2).matches("[-+]?\\d+") && strarr[i].substring(2, 3).matches(".")
                        && strarr[i].substring(3, 5).matches("[-+]?\\d+")) {

                    if(Integer.parseInt(strarr[i].substring(3, 5)) < 8){
                        date = strarr[i].substring(0, 6)+(year+1);
                    } else {
                        date = strarr[i].substring(0, 6)+year;}
                    /* time = strarr[i].substring(7, 12);*/
                    if(!strarr[i+1].equals("После")){

                        c1 = strarr[i + 2].trim();
                        c2 = strarr[i + 4].trim();
                        c1p1 = Integer.parseInt(strarr[i + 7].trim());
                        c2p1 = Integer.parseInt(strarr[i + 8].trim());
                        c1p2 = Integer.parseInt(strarr[i + 9].trim());
                        c2p2 = Integer.parseInt(strarr[i + 10].trim());
                        c1p3 = Integer.parseInt(strarr[i + 11].trim());
                        c2p3 = Integer.parseInt(strarr[i + 12].trim());
                    } else {
                        c1 = strarr[i + 4].trim();
                        c2 = strarr[i + 6].trim();
                        c1p1 = Integer.parseInt(strarr[i + 9].trim());
                        c2p1 = Integer.parseInt(strarr[i + 10].trim());
                        c1p2 = Integer.parseInt(strarr[i + 11].trim());
                        c2p2 = Integer.parseInt(strarr[i + 12].trim());
                        c1p3 = Integer.parseInt(strarr[i + 13].trim());
                        c2p3 = Integer.parseInt(strarr[i + 14].trim());
                    }
                    if (!sortMatches(modernDate(date), removeName(c1,l), removeName(c2,l))) {
                        if (!allmatches.isEmpty()) {
                            for (Match m : allmatches.values()) {
                                if (m.date().equals(modernDate(date)) && m.c1().equals(removeName(c1,l)) && m.c2().equals(removeName(c2,l))) {
                                    list.add(i);
                                }
                            }
                        }
                        allmatches.put(i, new Match(modernDate(date), removeName(c1,l), removeName(c2,l), c1p1, c2p1, c1p2, c2p2, c1p3, c2p3, c1p4, c2p4, searchLiga(removeName(c1,l))));
                    }
                }
            }
        }
        for (Integer i: list){
            allmatches.remove(i);
        }
    }
    public void newSetKof(TextArea ta, int a, Text text){
        allmatches.clear();
        getAllMatchFromBase();
        String[] strarr =  ta.getText().split("\n");

        String[] strarr1 = strarr[0].split(" ");
        double tb25 = 0, tb3 = 0, tb35 = 0, tb4 = 0, tb45 = 0, tb5 = 0, tb55 = 0, tb6 = 0, tb65 = 0, tb7 = 0, tb75 = 0, tb8 = 0, tb85 = 0, tb9 = 0;
        double tm25 = 0, tm3 = 0, tm35 = 0, tm4 = 0, tm45 = 0, tm5 = 0, tm55 = 0, tm6 = 0, tm65 = 0, tm7 = 0, tm75 = 0, tm8 = 0, tm85 = 0, tm9 = 0;

        double f155=0,f15=0,f145=0,f14=0,f135=0,f13=0,f125=0,f12=0,f115=0,f11=0,f105=0,f10=0;
        double f1_55=0,f1_5=0,f1_45=0,f1_4=0,f1_35=0,f1_3=0,f1_25=0,f1_2=0,f1_15=0,f1_1=0,f1_05=0;
        double f255=0, f25=0,f245=0,f24=0,f235=0,f23=0,f225=0,f22=0,f215=0,f21=0,f205=0,f20=0;
        double f2_55=0,f2_5=0,f2_45=0,f2_4=0,f2_35=0,f2_3=0,f2_25=0,f2_2=0,f2_15=0,f2_1=0,f2_05=0;
        String c1 = null;String c2 = null; String d = null;
        for(int i = 2; i < 17; i++ ){
            if(strarr[i].length() > 3){
                if (strarr[i].substring(0, 2).matches("[-+]?\\d+") && strarr[i].substring(2, 3).matches(".")
                        && strarr[i].substring(3, 5).matches("[-+]?\\d+")) {
                    d = strarr[i];}}}
        if(strarr1.length == 4){c1 = strarr1[0];c2 = strarr1[2];
        } else if (strarr1.length == 5) {
            if(strarr1[1].equals("-")){c1 = strarr1[0];c2 = strarr1[2] + " " + strarr1[3];}
            if(strarr1[2].equals("-")){c1 = strarr1[0]  + " " + strarr1[1];c2 = strarr1[3];}
        } else if (strarr1.length == 6) {
            if (strarr1[3].equals("-")){c1 = strarr1[0] + " " + strarr1[1] + " " + strarr1[2];c2 = strarr1[4];
            } else if (strarr1[1].equals("-")) {
                c1 = strarr1[0];c2 = strarr1[2] + " " + strarr1[3] + " " + strarr1[4];
            } else {
                c1 = strarr1[0] + " " + strarr1[1];c2 = strarr1[3] + " " + strarr1[4];}
        } else if (strarr1.length == 7) {
            if(strarr1[3].contains("-")){
                c1 = strarr1[0] + " " + strarr1[1] + " " + strarr1[2];c2 = strarr1[4] + " " + strarr1[5];
            } else { c1 = strarr1[0] + " " + strarr1[1];c2 = strarr1[3] + " " + strarr1[4] + " " + strarr1[5];}}

        c1 = removeName(c1,strarr[4]);c2 = removeName(c2,strarr[4]);

        Date date = dateIN(d);
        boolean b = false;
        for (Match m:allmatches_from_base.values()){
            if(m.date().equals(date) && m.c1().equals(c1) && m.c2().equals(c2)){
                b = true;
                for(int i = 0; i < strarr.length; i++){
                    if(strarr[i].equals("Winline.ru") || strarr[i].equals("Betboom.ru")){

                        switch (strarr[i+1]){
                            case "2.5" -> {tb25 = Double.parseDouble(strarr[i+2]);tm25 = Double.parseDouble(strarr[i+3]);}
                            case "3" ->   {tb3 = Double.parseDouble(strarr[i+2]);tm3 = Double.parseDouble(strarr[i+3]);}
                            case "3.5" -> {tb35 = Double.parseDouble(strarr[i+2]);tm35 = Double.parseDouble(strarr[i+3]);}
                            case "4" ->   {tb4 = Double.parseDouble(strarr[i+2]);tm4 = Double.parseDouble(strarr[i+3]);}
                            case "4.5" -> {tb45 = Double.parseDouble(strarr[i+2]);tm45 = Double.parseDouble(strarr[i+3]);}
                            case "5" ->   {tb5 = Double.parseDouble(strarr[i+2]);tm5 = Double.parseDouble(strarr[i+3]);}
                            case "5.5" -> {tb55 = Double.parseDouble(strarr[i+2]);tm55 = Double.parseDouble(strarr[i+3]);}
                            case "6" ->   {tb6 = Double.parseDouble(strarr[i+2]);tm6 = Double.parseDouble(strarr[i+3]);}
                            case "6.5" -> {tb65 = Double.parseDouble(strarr[i+2]);tm65 = Double.parseDouble(strarr[i+3]);}
                            case "7" ->   {tb7 = Double.parseDouble(strarr[i+2]);tm7 = Double.parseDouble(strarr[i+3]);}
                            case "7.5" -> {tb75 = Double.parseDouble(strarr[i+2]);tm75 = Double.parseDouble(strarr[i+3]);}
                            case "8" ->   {tb8 = Double.parseDouble(strarr[i+2]);tm8 = Double.parseDouble(strarr[i+3]);}
                            case "8.5" -> {tb85 = Double.parseDouble(strarr[i+2]);tm85 = Double.parseDouble(strarr[i+3]);}
                            case "9" ->   {tb9 = Double.parseDouble(strarr[i+2]);tm9 = Double.parseDouble(strarr[i+3]);}

                            case "-5.5" -> {f1_55 = Double.parseDouble(strarr[i+2]);f255 = Double.parseDouble(strarr[i+3]);}
                            case "-5" ->   {f1_5 = Double.parseDouble(strarr[i+2]);f25 = Double.parseDouble(strarr[i+3]);}
                            case "-4.5" -> {f1_45 = Double.parseDouble(strarr[i+2]);f245 = Double.parseDouble(strarr[i+3]);}
                            case "-4" ->   {f1_4 = Double.parseDouble(strarr[i+2]);f24 = Double.parseDouble(strarr[i+3]);}
                            case "-3.5" -> {f1_35 = Double.parseDouble(strarr[i+2]);f235 = Double.parseDouble(strarr[i+3]);}
                            case "-3" ->   {f1_3 = Double.parseDouble(strarr[i+2]);f23 = Double.parseDouble(strarr[i+3]);}
                            case "-2.5" -> {f1_25 = Double.parseDouble(strarr[i+2]);f225 = Double.parseDouble(strarr[i+3]);}
                            case "-2" ->   {f1_2 = Double.parseDouble(strarr[i+2]);f22 = Double.parseDouble(strarr[i+3]);}
                            case "-1.5" -> {f1_15 = Double.parseDouble(strarr[i+2]);f215 = Double.parseDouble(strarr[i+3]);}
                            case "-1" ->   {f1_1 = Double.parseDouble(strarr[i+2]);f21 = Double.parseDouble(strarr[i+3]);
                                if (strarr[i+5].equals("-1")){f10 = Double.parseDouble(strarr[i+9]);f20 = Double.parseDouble(strarr[i+10]);}else {
                                    f10 = Double.parseDouble(strarr[i+5]);f20 = Double.parseDouble(strarr[i+6]);}}
                            case "-0.5" -> {f1_05 = Double.parseDouble(strarr[i+2]);f205 = Double.parseDouble(strarr[i+3]);}
                            case "0" ->    {f10 = Double.parseDouble(strarr[i+2]);f20 = Double.parseDouble(strarr[i+3]);}
                            case "+0.5" -> {f105 = Double.parseDouble(strarr[i+2]);f2_05 = Double.parseDouble(strarr[i+3]);}
                            case "+1" ->   {f11 = Double.parseDouble(strarr[i+2]);f2_1 = Double.parseDouble(strarr[i+3]);}
                            case "+1.5" -> {f115 = Double.parseDouble(strarr[i+2]);f2_15 = Double.parseDouble(strarr[i+3]);}
                            case "+2" ->   {f12 = Double.parseDouble(strarr[i+2]);f2_2 = Double.parseDouble(strarr[i+3]);}
                            case "+2.5" -> {f125 = Double.parseDouble(strarr[i+2]);f2_25 = Double.parseDouble(strarr[i+3]);}
                            case "+3" ->   {f13 = Double.parseDouble(strarr[i+2]);f2_3 = Double.parseDouble(strarr[i+3]);}
                            case "+3.5" -> {f135 = Double.parseDouble(strarr[i+2]);f2_35 = Double.parseDouble(strarr[i+3]);}
                            case "+4" ->   {f14 = Double.parseDouble(strarr[i+2]);f2_4 = Double.parseDouble(strarr[i+3]);}
                            case "+4.5" -> {f145 = Double.parseDouble(strarr[i+2]);f2_45 = Double.parseDouble(strarr[i+3]);}
                            case "+5" ->   {f15 = Double.parseDouble(strarr[i+2]);f2_5 = Double.parseDouble(strarr[i+3]);}
                            case "+5.5" -> {f155 = Double.parseDouble(strarr[i+2]);f2_55 = Double.parseDouble(strarr[i+3]);}

                        }
                    }/*else if (strarr[i].equals("Winline.ru")){

                            switch (strarr[i+1]){
                                case "2.5" -> {tb25 = Double.parseDouble(strarr[i+2]);tm25 = Double.parseDouble(strarr[i+3]);}
                                case "3" ->   {tb3 = Double.parseDouble(strarr[i+2]);tm3 = Double.parseDouble(strarr[i+3]);}
                                case "3.5" -> {tb35 = Double.parseDouble(strarr[i+2]);tm35 = Double.parseDouble(strarr[i+3]);}
                                case "4" ->   {tb4 = Double.parseDouble(strarr[i+2]);tm4 = Double.parseDouble(strarr[i+3]);}
                                case "4.5" -> {tb45 = Double.parseDouble(strarr[i+2]);tm45 = Double.parseDouble(strarr[i+3]);}
                                case "5" ->   {tb5 = Double.parseDouble(strarr[i+2]);tm5 = Double.parseDouble(strarr[i+3]);}
                                case "5.5" -> {tb55 = Double.parseDouble(strarr[i+2]);tm55 = Double.parseDouble(strarr[i+3]);}
                                case "6" ->   {tb6 = Double.parseDouble(strarr[i+2]);tm6 = Double.parseDouble(strarr[i+3]);}
                                case "6.5" -> {tb65 = Double.parseDouble(strarr[i+2]);tm65 = Double.parseDouble(strarr[i+3]);}
                                case "7" ->   {tb7 = Double.parseDouble(strarr[i+2]);tm7 = Double.parseDouble(strarr[i+3]);}
                                case "7.5" -> {tb75 = Double.parseDouble(strarr[i+2]);tm75 = Double.parseDouble(strarr[i+3]);}
                                case "8" ->   {tb8 = Double.parseDouble(strarr[i+2]);tm8 = Double.parseDouble(strarr[i+3]);}
                                case "8.5" -> {tb85 = Double.parseDouble(strarr[i+2]);tm85 = Double.parseDouble(strarr[i+3]);}
                                case "9" ->   {tb9 = Double.parseDouble(strarr[i+2]);tm9 = Double.parseDouble(strarr[i+3]);}

                                case "-5.5" -> {f1_55 = Double.parseDouble(strarr[i+2]);f255 = Double.parseDouble(strarr[i+3]);}
                                case "-5" ->   {f1_5 = Double.parseDouble(strarr[i+2]);f25 = Double.parseDouble(strarr[i+3]);}
                                case "-4.5" -> {f1_45 = Double.parseDouble(strarr[i+2]);f245 = Double.parseDouble(strarr[i+3]);}
                                case "-4" ->   {f1_4 = Double.parseDouble(strarr[i+2]);f24 = Double.parseDouble(strarr[i+3]);}
                                case "-3.5" -> {f1_35 = Double.parseDouble(strarr[i+2]);f235 = Double.parseDouble(strarr[i+3]);}
                                case "-3" ->   {f1_3 = Double.parseDouble(strarr[i+2]);f23 = Double.parseDouble(strarr[i+3]);}
                                case "-2.5" -> {f1_25 = Double.parseDouble(strarr[i+2]);f225 = Double.parseDouble(strarr[i+3]);}
                                case "-2" ->   {f1_2 = Double.parseDouble(strarr[i+2]);f22 = Double.parseDouble(strarr[i+3]);}
                                case "-1.5" -> {f1_15 = Double.parseDouble(strarr[i+2]);f215 = Double.parseDouble(strarr[i+3]);}
                                case "-1" ->   {f1_1 = Double.parseDouble(strarr[i+2]);f21 = Double.parseDouble(strarr[i+3]);}
                                case "-0.5" -> {f1_05 = Double.parseDouble(strarr[i+2]);f205 = Double.parseDouble(strarr[i+3]);}
                                case "0" ->    {f10 = Double.parseDouble(strarr[i+2]);f20 = Double.parseDouble(strarr[i+3]);}
                                case "+0.5" -> {f105 = Double.parseDouble(strarr[i+2]);f2_05 = Double.parseDouble(strarr[i+3]);}
                                case "+1" ->   {f11 = Double.parseDouble(strarr[i+2]);f2_1 = Double.parseDouble(strarr[i+3]);}
                                case "+1.5" -> {f125 = Double.parseDouble(strarr[i+2]);f2_15 = Double.parseDouble(strarr[i+3]);}
                                case "+2" ->   {f12 = Double.parseDouble(strarr[i+2]);f2_2 = Double.parseDouble(strarr[i+3]);}
                                case "+2.5" -> {f125 = Double.parseDouble(strarr[i+2]);f2_25 = Double.parseDouble(strarr[i+3]);}
                                case "+3" ->   {f13 = Double.parseDouble(strarr[i+2]);f2_3 = Double.parseDouble(strarr[i+3]);}
                                case "+3.5" -> {f135 = Double.parseDouble(strarr[i+2]);f2_35 = Double.parseDouble(strarr[i+3]);}
                                case "+4" ->   {f14 = Double.parseDouble(strarr[i+2]);f2_4 = Double.parseDouble(strarr[i+3]);}
                                case "+4.5" -> {f145 = Double.parseDouble(strarr[i+2]);f2_45 = Double.parseDouble(strarr[i+3]);}
                                case "+5" ->   {f15 = Double.parseDouble(strarr[i+2]);f2_5 = Double.parseDouble(strarr[i+3]);}
                                case "+5.5" -> {f155 = Double.parseDouble(strarr[i+2]);f2_55 = Double.parseDouble(strarr[i+3]);}
                            }

                    }*/
                }
            }
            /* setKof(kof, c1, c2, date);*/
        }

        Kof kof = new Kof(tb25,tb3,tb35,tb4,tb45,tb5,tb55,tb6,tb65,tb7,tb75,tb8,tb85,tb9,
                tm25,tm3,tm35,tm4,tm45,tm5,tm55,tm6,tm65,tm7,tm75,tm8,tm85,tm9,
                f155,f15,f145,f14,f135,f13,f125,f12,f115,f11,f105,f10,
                f1_55,f1_5,f1_45,f1_4,f1_35,f1_3,f1_25,f1_2,f1_15,f1_1,f1_05,
                f255,f25,f245,f24,f235,f23,f225,f22,f215,f21,f205,f20,
                f2_55,f2_5,f2_45,f2_4,f2_35,f2_3,f2_25,f2_2,f2_15,f2_1,f2_05);
        /* System.out.println(kof);*/


        setKof(kof, c1, c2, date);
        text.setText("Данные успешно добавлены!");
        ta.setText("");
        if(!b){text.setText("Матч не найден");}

        /*String date = null, c1 = null, c2 = null; String tot = null;
        int c1p1 = 0, c2p1 = 0, c1p2 = 0, c2p2 = 0, c1p3 = -1, c2p3 = -1, c1p4 = -1, c2p4 = -1;

        for(int i = 0; i < strarr.length; i++) {
            if(strarr[i].length() > 0) {
                if (strarr[i].substring(0, 2).matches("[-+]?\\d+") && strarr[i].substring(2, 3).matches(".")) {
                    date = strarr[i];
                    c1 = strarr[i + 1].trim();
                    c2 = strarr[i + 3].trim();
                    tot = strarr[i + 4].trim();
                        if (!sortMatches(modernDate(date) , c1 , c2)) {
                            if(tot.contains(" OT ")){
                                tot = tot.substring(0, tot.lastIndexOf(" OT ") + 1);
                            }
                            tot = tot.substring(tot.lastIndexOf('(') + 1);
                            tot = tot.replaceAll("[\\(\\)\\[\\]\\{\\}]", "");

                            String[] da = tot.split(", ");

                            String[] da11 = da[0].split(":");
                            c1p1 = Integer.parseInt(da11[0]);
                            c2p1 = Integer.parseInt(da11[1]);
                            String[] da12 = da[1].split(":");
                            c1p2 = Integer.parseInt(da12[0]);
                            c2p2 = Integer.parseInt(da12[1]);
                            if (da.length > 2){
                                String[] da13 = da[2].split(":");
                                c1p3 = Integer.parseInt(da13[0]);
                                c2p3 = Integer.parseInt(da13[1].trim());
                            }
                            if (da.length > 3){
                                String[] da13 = da[2].split(":");
                                c1p3 = Integer.parseInt(da13[0]);
                                c2p3 = Integer.parseInt(da13[1].trim());
                            }
                            if(!allmatches.isEmpty()){
                                for (Match m: allmatches.values()) {
                                    if (m.date().equals(modernDate(date)) && m.c1().equals(c1) && m.c2().equals(c2)) {
                                        list.add(i);
                                    }
                                }
                            }
                            allmatches.put(i, new Match(modernDate(date), c1, c2, c1p1, c2p1, c1p2, c2p2, c1p3, c2p3, c1p4, c2p4, searchLiga(c1)));
                        }
                }
            }
        }
        for (Integer i: list){
            allmatches.remove(i);
        }*/
    }
    public void deleteP(){
        String delete = "DELETE r1 FROM new_table r1 INNER JOIN new_table r2 WHERE r1.date1 = r2.date1 AND " +
                " r1.command1 = r2.command1 AND r1.command2 = r2.command2 AND r1.id > r2.id";
        try {
            PreparedStatement prSt1 = getDbConnection().prepareStatement(delete);
            while (prSt1.execute()){povtor++;}
            prSt1.executeUpdate();

        } catch (SQLException | ClassNotFoundException e) {
            e.printStackTrace();
        }
    }
    //




    public ResultSet getAllMatchFromBase(){
        ResultSet resSet;

        String select = "SELECT * FROM new_table";
        try {
            PreparedStatement statement = getDbConnection().prepareStatement(select);
            resSet = statement.executeQuery();
            while (resSet.next()){
                allmatches_from_base.put(resSet.getInt(1), new Match(resSet.getDate(2),
                        resSet.getString(3), resSet.getString(4), resSet.getInt(5),
                        resSet.getInt(6), resSet.getInt(7), resSet.getInt(8),
                        resSet.getInt(9), resSet.getInt(10), resSet.getInt(11),
                        resSet.getInt(12), resSet.getString(13)));

            }
        } catch (Exception e) {
            throw new RuntimeException(e);
        } return resSet;
    }
    public ResultSet getAllMatchFromBaseWithSat(String liga){
        ResultSet resSet;
        String str = "";
        if(liga != null){str =" WHERE liga = '" + liga +"'";}
        String select = "SELECT * FROM new_table " + str;
        try {
            PreparedStatement statement = getDbConnection().prepareStatement(select);
            resSet = statement.executeQuery();
            while (resSet.next()){
                Kof kof = null;  int a = 14;
                if (    resSet.getDouble(a++) == 0 && resSet.getDouble(a++) == 0 && resSet.getDouble(a++) == 0 &&
                        resSet.getDouble(a++) == 0 && resSet.getDouble(a++) == 0 && resSet.getDouble(a++) == 0 &&
                        resSet.getDouble(a++) == 0 && resSet.getDouble(a++) == 0 && resSet.getDouble(a++) == 0 &&
                        resSet.getDouble(a++) == 0 && resSet.getDouble(a++) == 0 && resSet.getDouble(a++) == 0 &&
                        resSet.getDouble(a++) == 0 && resSet.getDouble(a++) == 0 && resSet.getDouble(a++) == 0 &&
                        resSet.getDouble(a++) == 0 && resSet.getDouble(a++) == 0 && resSet.getDouble(a++) == 0 &&
                        resSet.getDouble(a++) == 0 && resSet.getDouble(a++) == 0 && resSet.getDouble(a++) == 0 &&
                        resSet.getDouble(a++) == 0 && resSet.getDouble(a++) == 0 && resSet.getDouble(a++) == 0 &&
                        resSet.getDouble(a++) == 0 && resSet.getDouble(a++) == 0 && resSet.getDouble(a++) == 0 &&
                        resSet.getDouble(a++) == 0 && resSet.getDouble(a++) == 0 && resSet.getDouble(a++) == 0 &&
                        resSet.getDouble(a++) == 0 && resSet.getDouble(a++) == 0 && resSet.getDouble(a++) == 0 &&
                        resSet.getDouble(a++) == 0 && resSet.getDouble(a++) == 0 && resSet.getDouble(a++) == 0 &&
                        resSet.getDouble(a++) == 0 && resSet.getDouble(a++) == 0 && resSet.getDouble(a++) == 0 &&
                        resSet.getDouble(a++) == 0 && resSet.getDouble(a++) == 0 && resSet.getDouble(a++) == 0 &&
                        resSet.getDouble(a++) == 0 && resSet.getDouble(a++) == 0 && resSet.getDouble(a++) == 0 &&
                        resSet.getDouble(a++) == 0 && resSet.getDouble(a++) == 0 && resSet.getDouble(a++) == 0 &&
                        resSet.getDouble(a++) == 0 && resSet.getDouble(a++) == 0 && resSet.getDouble(a++) == 0 &&
                        resSet.getDouble(a++) == 0 && resSet.getDouble(a++) == 0 && resSet.getDouble(a++) == 0 &&
                        resSet.getDouble(a++) == 0 && resSet.getDouble(a++) == 0 && resSet.getDouble(a++) == 0 &&
                        resSet.getDouble(a++) == 0 && resSet.getDouble(a++) == 0 && resSet.getDouble(a++) == 0 &&
                        resSet.getDouble(a++) == 0 && resSet.getDouble(a++) == 0 && resSet.getDouble(a++) == 0 &&
                        resSet.getDouble(a++) == 0 && resSet.getDouble(a++) == 0 && resSet.getDouble(a++) == 0 &&
                        resSet.getDouble(a++) == 0 && resSet.getDouble(a++) == 0 && resSet.getDouble(a++) == 0 &&
                        resSet.getDouble(a++) == 0 && resSet.getDouble(a++) == 0 && resSet.getDouble(a++) == 0 &&
                        resSet.getDouble(a++) == 0 && resSet.getDouble(a) == 0){} else {
                    int i = 14;
                    kof = new Kof(
                            resSet.getDouble(i++),resSet.getDouble(i++),resSet.getDouble(i++),
                            resSet.getDouble(i++),resSet.getDouble(i++),resSet.getDouble(i++),
                            resSet.getDouble(i++),resSet.getDouble(i++),resSet.getDouble(i++),
                            resSet.getDouble(i++),resSet.getDouble(i++),resSet.getDouble(i++),
                            resSet.getDouble(i++),resSet.getDouble(i++),resSet.getDouble(i++),
                            resSet.getDouble(i++),resSet.getDouble(i++),resSet.getDouble(i++),
                            resSet.getDouble(i++),resSet.getDouble(i++),resSet.getDouble(i++),
                            resSet.getDouble(i++),resSet.getDouble(i++),resSet.getDouble(i++),
                            resSet.getDouble(i++),resSet.getDouble(i++),resSet.getDouble(i++),
                            resSet.getDouble(i++),resSet.getDouble(i++),resSet.getDouble(i++),
                            resSet.getDouble(i++),resSet.getDouble(i++),resSet.getDouble(i++),
                            resSet.getDouble(i++),resSet.getDouble(i++),resSet.getDouble(i++),
                            resSet.getDouble(i++),resSet.getDouble(i++),resSet.getDouble(i++),
                            resSet.getDouble(i++),resSet.getDouble(i++),resSet.getDouble(i++),
                            resSet.getDouble(i++),resSet.getDouble(i++),resSet.getDouble(i++),
                            resSet.getDouble(i++),resSet.getDouble(i++),resSet.getDouble(i++),
                            resSet.getDouble(i++),resSet.getDouble(i++),resSet.getDouble(i++),
                            resSet.getDouble(i++),resSet.getDouble(i++),resSet.getDouble(i++),
                            resSet.getDouble(i++),resSet.getDouble(i++),resSet.getDouble(i++),
                            resSet.getDouble(i++),resSet.getDouble(i++),resSet.getDouble(i++),
                            resSet.getDouble(i++),resSet.getDouble(i++),resSet.getDouble(i++),
                            resSet.getDouble(i++),resSet.getDouble(i++),resSet.getDouble(i++),
                            resSet.getDouble(i++),resSet.getDouble(i++),resSet.getDouble(i++),
                            resSet.getDouble(i++),resSet.getDouble(i++),resSet.getDouble(i++),
                            resSet.getDouble(i++),resSet.getDouble(i));

                }
                allmatches_from_base_with_stat.put(resSet.getInt(1), new MatchWithStat(resSet.getDate(2),
                        resSet.getString(3), resSet.getString(4), resSet.getInt(5),
                        resSet.getInt(6), resSet.getInt(7), resSet.getInt(8),
                        resSet.getInt(9), resSet.getInt(10), resSet.getInt(11),
                        resSet.getInt(12), resSet.getString(13), kof));

            }
        } catch (Exception e) {
            throw new RuntimeException(e);
        } return resSet;
    }
    public void recData() {
        for (Match m : allmatches.values()) {
            String insert = "INSERT INTO new_table (date1,command1,command2,c1p1,c2p1,c1p2,c2p2,c1p3,c2p3,c1p4,c2p4,liga) VALUES ('" +
                    m.date() + "','" + m.c1() + "','" + m.c2() + "'," + m.c1p1() + Z + m.c2p1() + Z + m.c1p2() + Z + m.c2p2() + Z +
                    m.c1p3() + Z + m.c2p3() + Z + m.c1p4() + Z + m.c2p4() + Z + "'" + m.liga() + "')";

            try {
                PreparedStatement prSt1 = getDbConnection().prepareStatement(insert);
                prSt1.executeUpdate();

            } catch (SQLException | ClassNotFoundException e) {
                e.printStackTrace();
            }
        }
    }
    public void recNewCash(String liga, Date d, String c1, String c2, String cash, String cash_f, String time,String cashcol_ov) {

        String insert = "INSERT INTO cash (liga,date,com1,com2,cashcol,cashcol_fora,time,cashcol_ov) " +
                "VALUES ('" + liga + "','" + d + "','" + c1 + "','" + c2 + "','" + cash +  "','" + cash_f + "','" + time +  "','" + cashcol_ov + "')";

        try {
            PreparedStatement prSt1 = getDbConnection().prepareStatement(insert);
            prSt1.executeUpdate();

        } catch (SQLException | ClassNotFoundException e) {
            e.printStackTrace();
        }

    }
    public void recNewCash1(String liga, Date d, String cashcol_ov ) {

        String update = "UPDATE cash SET cashcol_ov='" + cashcol_ov +
                "' WHERE liga = '" + liga + "' AND date = '" + d + "'";
        try {
            PreparedStatement prSt = getDbConnection().prepareStatement(update);
            prSt.executeUpdate();
        } catch (SQLException | ClassNotFoundException e) {
            e.printStackTrace();
        }
    }
    public ResultSet searchA(int a, String c1, String c2){
        ResultSet resSet;
        String str = null;
        if(c1 != null && c2 != null){
            str = "command1 = '" + c1 + "' OR command2 = '" + c2 + "'";
        }else if (c1 != null && c2 == null){
            str = "command1 = '" + c1 + "'";
        }else if (c1 == null && c2 != null){
            str = "command2 = '" + c2 + "'";
        }
        String select = "SELECT * FROM new_table WHERE " + str + " ORDER BY date1 DESC LIMIT " + a;
        try {
            PreparedStatement statement = getDbConnection().prepareStatement(select);
            resSet = statement.executeQuery();

        } catch (Exception e) {
            throw new RuntimeException(e);
        } return resSet;
    }
    public ResultSet searchB(int a, String c1, String c2, Date date, String str1){
        ResultSet resSet;
        if (str1 == null || str1.equals("")){
            str1 = "";
        } else { str1 = " AND liga ='" + str1 + "' ";}
        String str = null;
        if(c1 != null && c2 != null){
            str = "command1 = '" + c1 + "' AND command2 = '" + c2 + "'";
        }else if (c1 != null && c2 == null){
            str = "command1 = '" + c1 + "'";
        }else if (c1 == null && c2 != null){
            str = "command2 = '" + c2 + "'";
        }
        String select = "SELECT * FROM new_table WHERE " + str + str1 + " AND date1 < '" + date + "' ORDER BY date1  DESC LIMIT " + a;
        try {
            PreparedStatement statement = getDbConnection().prepareStatement(select);
            resSet = statement.executeQuery();

        } catch (Exception e) {
            throw new RuntimeException(e);
        } return resSet;
    }
    public ResultSet searchE(int a, String c1, String c2, Date date, String str1){
        ResultSet resSet;
        if (str1 == null || str1.equals("")){
            str1 = "";
        } else { str1 = " AND liga ='" + str1 + "' ";}
        String str = null;
        if(c1 != null && c2 != null){
            str = "command1 = '" + c1 + "' AND command2 = '" + c2 + "' OR command1 = '" + c2 + "' AND command2 = '" + c1 + "'";
        }else if (c1 != null && c2 == null){
            str = "command1 = '" + c1 + "'";
        }else if (c1 == null && c2 != null){
            str = "command2 = '" + c2 + "'";
        }
        String select = "SELECT * FROM new_table WHERE " + str + str1 + " AND date1 < '" + date + "' ORDER BY date1  DESC LIMIT " + a;
        try {
            PreparedStatement statement = getDbConnection().prepareStatement(select);
            resSet = statement.executeQuery();

        } catch (Exception e) {
            throw new RuntimeException(e);
        } return resSet;
    }
    public ResultSet searchC(int a, String c1, String c2, Date date, String str1){
        ResultSet resSet;
        if (str1 == null || str1.equals("")){
            str1 = "";
        } else { str1 = " AND liga ='" + str1 + "' ";}
        String str = null;
        if(c1 != null && c2 != null){
            str = "command1 = '" + c1 + "' AND command2 = '" + c2 + "'";
        }else if (c1 != null && c2 == null){
            str = "command1 = '" + c1 + "'";
        }else if (c1 == null && c2 != null){
            str = "command2 = '" + c2 + "'";
        }
        String select = "SELECT * FROM new_table WHERE " + str + str1 + " ORDER BY date1 < '" + date + "' DESC LIMIT " + a;
        try {
            PreparedStatement statement = getDbConnection().prepareStatement(select);
            resSet = statement.executeQuery();

        } catch (Exception e) {
            throw new RuntimeException(e);
        } return resSet;
    }
    public ResultSet searchG(String liga){
        ResultSet resSet;
        String str = null;

        String select = "SELECT SUM(c1p1),SUM(c1p2),SUM(c1p3),SUM(c2p1),SUM(c2p2),SUM(c2p3),count(*) FROM new_table WHERE " +
                "liga ='" + liga + "' AND date1 >= '2024-09-01' AND date1 < '2025-07-01'";
        try {
            PreparedStatement statement = getDbConnection().prepareStatement(select);
            resSet = statement.executeQuery();

        } catch (Exception e) {
            throw new RuntimeException(e);
        } return resSet;
    }
    public ResultSet searchH(String c1, String c2, Date date, String str1){
        ResultSet resSet;
        if (str1 == null || str1.equals("")){
            str1 = "";
        } else { str1 = " AND liga ='" + str1 + "' ";}
        String str = null;
        if(c1 != null && c2 != null){
            str = "command1 = '" + c1 + "' AND command2 = '" + c2 + "'";
        }else if (c1 != null && c2 == null){
            str = "command1 = '" + c1 + "'";
        }else if (c1 == null && c2 != null){
            str = "command2 = '" + c2 + "'";
        }
        String select = "SELECT * FROM new_table WHERE " + str + str1 + " AND date1 > '" + date +"'";
        try {
            PreparedStatement statement = getDbConnection().prepareStatement(select);
            resSet = statement.executeQuery();

        } catch (Exception e) {
            throw new RuntimeException(e);
        } return resSet;
    }
    public ResultSet  searchLastMatch1(String liga){
        ResultSet resSet;
        String select = "SELECT date1,command1,command2  FROM new_table where liga = '" + liga + "' order by date1 desc limit 1";

        try {
            PreparedStatement statement = getDbConnection().prepareStatement(select);
            resSet = statement.executeQuery();
        } catch (Exception e) {
            throw new RuntimeException(e);
        } return resSet;
    }
    public ResultSet  searchLastMatch2(String liga){
        ResultSet resSet;
        String select = "SELECT date,com1,com2,cashcol,cashcol_fora,time,cashcol_ov FROM cash where liga = '" + liga + "' order by date desc limit 1";
        try {
            PreparedStatement statement = getDbConnection().prepareStatement(select);
            resSet = statement.executeQuery();

        } catch (Exception e) {
            throw new RuntimeException(e);
        } return resSet;
    }
    public boolean searchLastMatch(String liga) throws SQLException {
        boolean b = false;Date d1 = null,d2 = null;String s11 = null, s21 = null, s22 = null, s12 = null;
        ResultSet resSet = searchLastMatch1(liga);
        while (resSet.next()){
            d1 = resSet.getDate(1);s11 = resSet.getString(2);s12 = resSet.getString(3);}
        ResultSet resSet1 = searchLastMatch2(liga);
        while (resSet1.next()){
            d2 = resSet1.getDate(1);s21 = resSet1.getString(2);s22 = resSet1.getString(3);}
        if(d1.equals(d2) && s11.equals(s21) && s12.equals(s22)){
            b = true;
        };
        return b;
    }
    public void setCommand(ChoiceBox<String> command) {
        spisok();
        ObservableList<String> observableList = FXCollections.observableArrayList();

        for (String s:set) {
            observableList.add(s);
        }
        Collections.sort(observableList);
        command.setItems(observableList);

    }
    private void setKof(Kof kof, String c1, String c2, Date date){
        String str = "";
        if(kof.tb25() != 0){str = str + "tb25=" + kof.tb25() + ",";}if(kof.tb3() != 0){str = str + "tb3=" + kof.tb3() + ",";}
        if(kof.tb35() != 0){str = str + "tb35=" + kof.tb35() + ",";}if(kof.tb4() != 0){str = str + "tb4=" + kof.tb4() + ",";}
        if(kof.tb45() != 0){str = str + "tb45=" + kof.tb45() + ",";}if(kof.tb5() != 0){str = str + "tb5=" + kof.tb5() + ",";}
        if(kof.tb55() != 0){str = str + "tb55=" + kof.tb55() + ",";}if(kof.tb6() != 0){str = str + "tb6=" + kof.tb6() + ",";}
        if(kof.tb65() != 0){str = str + "tb65=" + kof.tb65() + ",";}if(kof.tb7() != 0){str = str + "tb7=" + kof.tb7() + ",";}
        if(kof.tb75() != 0){str = str + "tb75=" + kof.tb75() + ",";}if(kof.tb8() != 0){str = str + "tb8=" + kof.tb8() + ",";}
        if(kof.tb85() != 0){str = str + "tb85=" + kof.tb85() + ",";}if(kof.tb9() != 0){str = str + "tb9=" + kof.tb9() + ",";}
        if(kof.tm25() != 0){str = str + "tm25=" + kof.tm25() + ",";}if(kof.tm3() != 0){str = str + "tm3=" + kof.tm3() + ",";}
        if(kof.tm35() != 0){str = str + "tm35=" + kof.tm35() + ",";}if(kof.tm4() != 0){str = str + "tm4=" + kof.tm4() + ",";}
        if(kof.tm45() != 0){str = str + "tm45=" + kof.tm45() + ",";}if(kof.tm5() != 0){str = str + "tm5=" + kof.tm5() + ",";}
        if(kof.tm55() != 0){str = str + "tm55=" + kof.tm55() + ",";}if(kof.tm6() != 0){str = str + "tm6=" + kof.tm6() + ",";}
        if(kof.tm65() != 0){str = str + "tm65=" + kof.tm65() + ",";}if(kof.tm7() != 0){str = str + "tm7=" + kof.tm7() + ",";}
        if(kof.tm75() != 0){str = str + "tm75=" + kof.tm75() + ",";}if(kof.tm8() != 0){str = str + "tm8=" + kof.tm8() + ",";}
        if(kof.tm85() != 0){str = str + "tm85=" + kof.tm85() + ",";}if(kof.tm9() != 0){str = str + "tm9=" + kof.tm9() + ",";}

        if(kof.f10() != 0){str = str + "f10=" + kof.f10() + ",";}
        if(kof.f105() != 0){str = str + "f105=" + kof.f105() + ",";}if(kof.f11() != 0){str = str + "f11=" + kof.f11() + ",";}
        if(kof.f115() != 0){str = str + "f115=" + kof.f115() + ",";}if(kof.f12() != 0){str = str + "f12=" + kof.f12() + ",";}
        if(kof.f125() != 0){str = str + "f125=" + kof.f125() + ",";}if(kof.f13() != 0){str = str + "f13=" + kof.f13() + ",";}
        if(kof.f135() != 0){str = str + "f135=" + kof.f135() + ",";}if(kof.f14() != 0){str = str + "f14=" + kof.f14() + ",";}
        if(kof.f145() != 0){str = str + "f145=" + kof.f145() + ",";}if(kof.f15() != 0){str = str + "f15=" + kof.f15() + ",";}
        if(kof.f155() != 0){str = str + "f155=" + kof.f155() + ",";}
        if(kof.f1_05() != 0){str = str + "f1_05=" + kof.f1_05() + ",";}if(kof.f1_1() != 0){str = str + "f1_1=" + kof.f1_1() + ",";}
        if(kof.f1_15() != 0){str = str + "f1_15=" + kof.f1_15() + ",";}if(kof.f1_2() != 0){str = str + "f1_2=" + kof.f1_2() + ",";}
        if(kof.f1_25() != 0){str = str + "f1_25=" + kof.f1_25() + ",";}if(kof.f1_3() != 0){str = str + "f1_3=" + kof.f1_3() + ",";}
        if(kof.f1_35() != 0){str = str + "f1_35=" + kof.f1_35() + ",";}if(kof.f1_4() != 0){str = str + "f1_4=" + kof.f1_4() + ",";}
        if(kof.f1_45() != 0){str = str + "f1_45=" + kof.f1_45() + ",";}if(kof.f1_5() != 0){str = str + "f1_5=" + kof.f1_5() + ",";}
        if(kof.f1_55() != 0){str = str + "f1_55=" + kof.f1_55() + ",";}
        if(kof.f20() != 0){str = str + "f20=" + kof.f20() + ",";}
        if(kof.f205() != 0){str = str + "f205=" + kof.f205() + ",";}if(kof.f21() != 0){str = str + "f21=" + kof.f21() + ",";}
        if(kof.f215() != 0){str = str + "f215=" + kof.f215() + ",";}if(kof.f22() != 0){str = str + "f22=" + kof.f22() + ",";}
        if(kof.f225() != 0){str = str + "f225=" + kof.f225() + ",";}if(kof.f23() != 0){str = str + "f23=" + kof.f23() + ",";}
        if(kof.f235() != 0){str = str + "f235=" + kof.f235() + ",";}if(kof.f24() != 0){str = str + "f24=" + kof.f24() + ",";}
        if(kof.f245() != 0){str = str + "f245=" + kof.f245() + ",";}if(kof.f25() != 0){str = str + "f25=" + kof.f25() + ",";}
        if(kof.f255() != 0){str = str + "f255=" + kof.f255() + ",";}
        if(kof.f2_05() != 0){str = str + "f2_05=" + kof.f2_05() + ",";}if(kof.f2_1() != 0){str = str + "f2_1=" + kof.f2_1() + ",";}
        if(kof.f2_15() != 0){str = str + "f2_15=" + kof.f2_15() + ",";}if(kof.f2_2() != 0){str = str + "f2_2=" + kof.f2_2() + ",";}
        if(kof.f2_25() != 0){str = str + "f2_25=" + kof.f2_25() + ",";}if(kof.f2_3() != 0){str = str + "f2_3=" + kof.f2_3() + ",";}
        if(kof.f2_35() != 0){str = str + "f2_35=" + kof.f2_35() + ",";}if(kof.f2_4() != 0){str = str + "f2_4=" + kof.f2_4() + ",";}
        if(kof.f2_45() != 0){str = str + "f2_45=" + kof.f2_45() + ",";}if(kof.f2_5() != 0){str = str + "f2_5=" + kof.f2_5() + ",";}
        if(kof.f2_55() != 0){str = str + "f2_55=" + kof.f2_55() + ",";}

        str = str.substring(0, str.length()-1);

        String update = "UPDATE new_table SET " + str +
                " WHERE command1 = '" + c1 + "' AND command2 = '" + c2 + "' AND date1 = '" + date + "'";
        try {
            PreparedStatement prSt = getDbConnection().prepareStatement(update);
            prSt.executeUpdate();
        } catch (SQLException | ClassNotFoundException e) {
            e.printStackTrace();
        }
    }

    public ResultSet spisok(){
        ResultSet resSet;

        String select = "SELECT command1 FROM new_table";
        try {
            PreparedStatement statement = getDbConnection().prepareStatement(select);
            resSet = statement.executeQuery();
            while (resSet.next()){
                set.add(resSet.getString(1));
            }
        } catch (Exception e) {
            throw new RuntimeException(e);
        } return resSet;
    }
    private Connection getDbConnection() throws ClassNotFoundException, SQLException {
        String host = "";String port = "";String scheme_name = "";String user = ""; String pas = "";
        switch (System.getenv("COMPUTERNAME")){
            case "WS04" -> {host = DB_HOST;port=DB_PORT;scheme_name= DB_SCHEMA_NAME_W;user= DB_USER_W;pas= DB_PASSWORD_W; }
            case "WIN-D1P09T8OAKO" -> {host = DB_HOST;port=DB_PORT;scheme_name= DB_SCHEMA_NAME_HM;user= DB_USER_HM;pas= DB_PASSWORD_HM; }
        }
        if(System.getenv("COMPUTERNAME").equals("WS04")){

        }
        String connectionString = "jdbc:mysql://" + host + ":" + port + "/" + scheme_name + "?useUnicode=true&useSSL=true&useJDBCCompliantTimezoneShift=true&useLegacyDatetimeCode=false&serverTimezone=UTC";
        try {
            Class.forName("com.mysql.cj.jdbc.Driver");

            dbConnection = DriverManager.getConnection(connectionString, user, pas);
            /*if (!dbConnection.isClosed()) {
                System.out.println("Соединение с БД установлено");
            }*/
        } catch (SQLException e) {
            /*  System.out.println("Не удалось загрузить класс драйвера");*/
        }
        return dbConnection;
    }
}
