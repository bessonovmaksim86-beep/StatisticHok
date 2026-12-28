import java.io.*;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.*;

/** Бэктест по той же логике, что и StaticsBase (сначала ставка, потом сигнал). */
public class Backtest2 {
    static final int DATE=1,C1=2,C2=3,P1H=4,P1G=5,P2H=6,P2G=7,P3H=8,P3G=9,P4H=10,P4G=11,LIGA=12;
    static final int F115=49, F215=72;
    static final double BASE = 1.0; static final int SERIA = 3;

    record M(LocalDate date, String c1, String c2, int gh, int ga, String liga, Double f115, Double f215) {}

    static List<String> splitTuple(String s) {
        List<String> o = new ArrayList<>(); StringBuilder c = new StringBuilder(); boolean q = false;
        for (int i = 0; i < s.length(); i++) { char ch = s.charAt(i);
            if (ch=='\''){q=!q;c.append(ch);continue;}
            if (ch==','&&!q){o.add(c.toString().trim());c.setLength(0);continue;}
            c.append(ch);}
        o.add(c.toString().trim()); return o;
    }
    static Double num(String v){ if(v==null)return null; v=v.trim();
        if(v.isEmpty()||v.equalsIgnoreCase("NULL"))return null;
        try{double d=Double.parseDouble(v);return d==0?null:d;}catch(Exception e){return null;} }
    static String str(String v){ v=v.trim(); return v.length()>=2&&v.startsWith("'")&&v.endsWith("'")?v.substring(1,v.length()-1):v; }

    static int raznica(M m){ return m.gh()-m.ga(); }
    static String rez(M m, String t){
        if(m.c1().equals(t)) return m.gh()>m.ga()?"W":m.gh()<m.ga()?"L":"D";
        if(m.c2().equals(t)) return m.ga()>m.gh()?"W":m.ga()<m.gh()?"L":"D";
        return null;
    }

    static class Acc { int b,w,l,ms; double st,p,mxS,peak,dd;
        void add(double s,double pr,String r,int sh){ b++;st+=s;p+=pr;mxS=Math.max(mxS,s);
            if("W".equals(r))w++;else l++; ms=Math.max(ms,sh);
            if(p>peak)peak=p; if(p-peak<dd)dd=p-peak; }
        double roi(){ return st>0?p*100/st:0; } }

    static void show(String name, String rezhim, Acc a){
        if(a.b==0){ System.out.printf("  %-11s %-11s : нет ставок%n", name, rezhim); return; }
        System.out.printf("  %-11s %-11s : ставок=%4d В=%3d П=%3d (%3.0f%%) оборот=%8.1f прибыль=%+8.1f ROI=%+6.1f%% дох/став=%+.3f макс.став=%8.1f шаг=%2d просадка=%+8.1f банк~%.0f%n",
            name, rezhim, a.b, a.w, a.l, 100.0*a.w/a.b, a.st, a.p, a.roi(), a.p/a.b, a.mxS, a.ms, a.dd, a.mxS*2);
    }

    /** Последовательное склейка двух счетов (для сводки по лигам). */
    static Acc merge(Acc a, Acc b){
        if (b==null) return a;
        if (a==null) { Acc c=new Acc(); c.b=b.b;c.w=b.w;c.l=b.l;c.ms=b.ms;c.st=b.st;c.p=b.p;c.mxS=b.mxS;c.peak=b.peak;c.dd=b.dd; return c; }
        double p0 = a.p;
        a.b+=b.b; a.w+=b.w; a.l+=b.l; a.ms=Math.max(a.ms,b.ms); a.st+=b.st; a.p=p0+b.p;
        a.mxS=Math.max(a.mxS,b.mxS);
        a.peak=Math.max(a.peak, p0+b.peak);
        a.dd=Math.min(a.dd, p0+b.dd);
        return a;
    }

    public static void main(String[] a) throws Exception {
        String path = a.length>0?a[0]:"Dump20260115/rune_new_table.sql";
        List<M> ms = new ArrayList<>();
        try (BufferedReader br = new BufferedReader(new InputStreamReader(new FileInputStream(path), StandardCharsets.UTF_8))) {
            String line;
            while ((line = br.readLine()) != null) {
                if (!line.startsWith("INSERT INTO")) continue;
                int vp = line.indexOf("VALUES"); if (vp<0) continue;
                String body = line.substring(vp+6);
                int d=0; boolean q=false; int s=-1;
                for (int i=0;i<body.length();i++){ char ch=body.charAt(i);
                    if(ch=='\''){q=!q;continue;} if(q)continue;
                    if(ch=='('){if(d==0)s=i+1;d++;}
                    else if(ch==')'){d--; if(d==0&&s>=0){
                        List<String> v=splitTuple(body.substring(s,i));
                        if(v.size()>LIGA){ try{
                            int p4h=Integer.parseInt(v.get(P4H).trim()), p4g=Integer.parseInt(v.get(P4G).trim());
                            int gh=Integer.parseInt(v.get(P1H).trim())+Integer.parseInt(v.get(P2H).trim())+Integer.parseInt(v.get(P3H).trim())+Math.max(p4h,0);
                            int ga=Integer.parseInt(v.get(P1G).trim())+Integer.parseInt(v.get(P2G).trim())+Integer.parseInt(v.get(P3G).trim())+Math.max(p4g,0);
                            ms.add(new M(LocalDate.parse(str(v.get(DATE))),str(v.get(C1)),str(v.get(C2)),gh,ga,str(v.get(LIGA)),num(v.get(F115)),num(v.get(F215))));
                        }catch(Exception ignored){} } s=-1; } } }
            }
        }
        System.out.println("Матчей: "+ms.size());

        // все лиги, у которых есть кэфы, по убыванию числа матчей с кэфами
        Map<String,Integer> ligaKof = new TreeMap<>();
        for (M m : ms) if (m.f115()!=null || m.f215()!=null) ligaKof.merge(m.liga(),1,Integer::sum);
        List<String> ligi = new ArrayList<>(ligaKof.keySet());
        ligi.sort((x,y)->ligaKof.get(y)-ligaKof.get(x));
        System.out.println("Лиги с кэфами (матчей): "+ligaKof);

        // покрытие коэффициентами по сезонам
        Map<Integer,Integer> kofPoSezonam = new TreeMap<>();
        for (M m : ms) if (m.f115()!=null || m.f215()!=null)
            kofPoSezonam.merge(m.date().getMonthValue()>=9?m.date().getYear():m.date().getYear()-1,1,Integer::sum);
        System.out.println("Матчей с кэфом форы ±1.5 по сезонам: "+kofPoSezonam);

        // сводка по всем лигам для сезонов 2024/2025 и 2025/2026
        Map<String,Acc> total = new TreeMap<>();

        for (String liga : ligi) {
            List<M> lm = new ArrayList<>(); for (M m : ms) if (m.liga().equals(liga)) lm.add(m);
            lm.sort(Comparator.comparing(M::date));
            if (lm.isEmpty()) continue;
            Map<String,List<M>> byT = new TreeMap<>();
            for (M m : lm){ byT.computeIfAbsent(m.c1(),k->new ArrayList<>()).add(m); byT.computeIfAbsent(m.c2(),k->new ArrayList<>()).add(m); }
            for (List<M> l : byT.values()) l.sort(Comparator.comparing(M::date));

            TreeSet<Integer> gody = new TreeSet<>();
            for (M m : lm) gody.add(m.date().getMonthValue()>=9?m.date().getYear():m.date().getYear()-1);
            System.out.println("\n===== "+liga+" ===== сезоны в данных: "+gody);

            for (int g : gody) {
                LocalDate from = LocalDate.of(g,9,1), to = LocalDate.of(g+1,8,31);
                Map<String,Acc> res = new TreeMap<>();
                for (Map.Entry<String,List<M>> e : byT.entrySet()) {
                    String t = e.getKey();
                    List<M> in = new ArrayList<>();
                    for (M m : e.getValue()){ LocalDate d=m.date(); if(!d.isBefore(from)&&!d.isAfter(to)) in.add(m); }
                    if (in.isEmpty()) continue;
                    for (boolean mart : new boolean[]{false,true}) {
                        runMart(in,t,mart,res); runZaslon(in,t,mart,res);
                        runKacheli(in,t,mart,res); runTrend(in,t,mart,res);
                    }
                }
                System.out.println("  --- сезон "+g+"/"+(g+1)+" ---");
                for (String k : new String[]{"Март|флэт","Март|март","Заслон|флэт","Заслон|март","Качели|флэт","Качели|март","Трендовая|флэт","Трендовая|март"}) {
                    Acc acc = res.get(k); if (acc==null) { System.out.printf("  %-11s %-11s : нет ставок%n", k.split("\\|")[0], k.split("\\|")[1]); continue; }
                    String[] parts = k.split("\\|");
                    show(parts[0], parts[1].equals("март")?"мартингейл":"флэт", acc);
                    if (g >= 2024) { total.merge(k, acc, Backtest2::merge); }
                }
            }
        }

        // сводка по всем лигам (2024/2025 + 2025/2026)
        System.out.println("\n===== ИТОГО ВСЕ ЛИГИ (2024/2025 + 2025/2026) =====");
        for (String k : new String[]{"Март|флэт","Март|март","Заслон|флэт","Заслон|март","Качели|флэт","Качели|март","Трендовая|флэт","Трендовая|март"}) {
            Acc acc = total.get(k); if (acc==null) { System.out.printf("  %-11s %-11s : нет ставок%n", k.split("\\|")[0], k.split("\\|")[1]); continue; }
            String[] parts = k.split("\\|");
            show(parts[0], parts[1].equals("март")?"мартингейл":"флэт", acc);
        }
    }

    static Acc acc(Map<String,Acc> r, String k){ return r.computeIfAbsent(k,x->new Acc()); }

    static void runMart(List<M> ms, String t, boolean mart, Map<String,Acc> r){
        String streak=null, dir=null; int len=0, shag=1; double stake=BASE, lost=0;
        Acc a = acc(r, "Март|"+(mart?"март":"флэт"));
        for (M m : ms){
            if (dir!=null){
                boolean home=m.c1().equals(t);
                Double k = dir.equals("W") ? (home?m.f115():m.f215()) : (home?m.f215():m.f115());
                if (k!=null && k>1){
                    boolean onHome = dir.equals("W")?home:!home;
                    boolean won = raznica(m)*(onHome?1:-1) > -1.5;
                    double bet = mart?stake:BASE;
                    a.add(bet, won?bet*(k-1):-bet, won?"W":"L", shag);
                    if(won){dir=null;stake=BASE;lost=0;shag=1;}
                    else if(mart){lost+=stake;shag++;stake=Math.ceil((lost+BASE)/(k-1)*100)/100.0;}
                    else {dir=null;shag=1;}
                }
            }
            String x = rez(m,t);
            if (x==null||x.equals("D")){streak=null;len=0;}
            else if (x.equals(streak)) len++;
            else {streak=x;len=1;}
            if (dir==null && len>=SERIA){dir=streak;stake=BASE;lost=0;shag=1;}
        }
    }

    static void runZaslon(List<M> ms, String t, boolean mart, Map<String,Acc> r){
        String dir=null; int len=0,shag=1; double stake=BASE,lost=0;
        Acc a = acc(r,"Заслон|"+(mart?"март":"флэт"));
        for (M m : ms){
            if (dir!=null){
                boolean home=m.c1().equals(t);
                Double k = home?m.f115():m.f215();
                if (k!=null&&k>1){
                    boolean won = raznica(m)*(home?1:-1) > -1.5;
                    double bet=mart?stake:BASE;
                    a.add(bet, won?bet*(k-1):-bet, won?"W":"L", shag);
                    if(won){dir=null;stake=BASE;lost=0;shag=1;}
                    else if(mart){lost+=stake;shag++;stake=Math.ceil((lost+BASE)/(k-1)*100)/100.0;}
                    else {dir=null;shag=1;}
                }
            }
            // важно: считаем от команды t, а не от хозяина
            String x = rez(m,t);
            if ("L".equals(x)) len++; else len=0;
            if (dir==null&&len>=SERIA){dir="L";stake=BASE;lost=0;shag=1;}
        }
    }

    static void runKacheli(List<M> ms, String t, boolean mart, Map<String,Acc> r){
        String dir=null; int len=0,shag=1; double stake=BASE,lost=0;
        Acc a = acc(r,"Качели|"+(mart?"март":"флэт"));
        for (M m : ms){
            if (dir!=null){
                boolean home=m.c1().equals(t);
                Double k = home?m.f215():m.f115();
                if (k!=null&&k>1){
                    boolean onHome=!home;
                    boolean won = raznica(m)*(onHome?1:-1) > -1.5;
                    double bet=mart?stake:BASE;
                    a.add(bet, won?bet*(k-1):-bet, won?"W":"L", shag);
                    if(won){dir=null;stake=BASE;lost=0;shag=1;}
                    else if(mart){lost+=stake;shag++;stake=Math.ceil((lost+BASE)/(k-1)*100)/100.0;}
                    else {dir=null;shag=1;}
                }
            }
            String x = rez(m,t);
            if ("W".equals(x)) len++; else len=0;
            if (dir==null&&len>=SERIA){dir="W";stake=BASE;lost=0;shag=1;}
        }
    }

    static void runTrend(List<M> ms, String t, boolean mart, Map<String,Acc> r){
        Deque<String> last5 = new ArrayDeque<>(); String dir=null; int shag=1; double stake=BASE,lost=0;
        Acc a = acc(r,"Трендовая|"+(mart?"март":"флэт"));
        for (M m : ms){
            if (dir!=null){
                boolean home=m.c1().equals(t); Double k; boolean onHome;
                if (dir.equals("W")){ k=home?m.f115():m.f215(); onHome=home; }
                else { k=home?m.f215():m.f115(); onHome=!home; }
                if (k!=null&&k>1){
                    boolean won = raznica(m)*(onHome?1:-1) > -1.5;
                    double bet=mart?stake:BASE;
                    a.add(bet, won?bet*(k-1):-bet, won?"W":"L", shag);
                    if(won){dir=null;stake=BASE;lost=0;shag=1;}
                    else if(mart){lost+=stake;shag++;stake=Math.ceil((lost+BASE)/(k-1)*100)/100.0;}
                    else {dir=null;shag=1;}
                }
            }
            String x = rez(m,t); if (x==null) continue;
            last5.addLast(x); if (last5.size()>5) last5.removeFirst();
            if (dir==null && last5.size()==5){
                int w=0,l=0; for(String s:last5){ if(s.equals("W"))w++; else if(s.equals("L"))l++; }
                if (w>=4){dir="W";stake=BASE;lost=0;shag=1;}
                else if (l>=4){dir="L";stake=BASE;lost=0;shag=1;}
            }
        }
    }
}
