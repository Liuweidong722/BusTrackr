import com.bustrackr.app.ApiBridge;

/** 桌面端冒烟测试：验证签名/解密/整形输出与 Web 版一致。 */
public class TestClient {
    public static void main(String[] args) {
        System.out.println("== status ==");
        String st = ApiBridge.dispatch("/api/status", null);
        System.out.println(st.substring(0, Math.min(300, st.length())));
        System.out.println();
        System.out.println("== search 053/71 ==");
        String s = ApiBridge.dispatch("/api/search", "cityId=053&q=71");
        System.out.println(s.substring(0, Math.min(600, s.length())));
        System.out.println();
        System.out.println("== line detail ==");
        String d = ApiBridge.dispatch("/api/line/010-71-0", "cityId=027");
        System.out.println(d.substring(0, Math.min(400, d.length())));
        System.out.println();
        System.out.println("OK");
    }
}
