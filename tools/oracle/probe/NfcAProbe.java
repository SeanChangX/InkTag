import java.lang.reflect.*; import android.os.Bundle; import android.nfc.Tag; import android.nfc.tech.NfcA;
public class NfcAProbe { static boolean present = true; static int connectRet = 0;
 public static void main(String[] a) throws Exception {
  Class<?> itf = Class.forName("android.nfc.INfcTag");
  final Constructor<?> trc = Class.forName("android.nfc.TransceiveResult").getConstructor(int.class, byte[].class);
  Object svc = Proxy.newProxyInstance(NfcAProbe.class.getClassLoader(), new Class<?>[]{itf}, (p, m, args) -> {
    if (!m.getName().equals("isTagUpToDate")) System.out.println("   svc." + m.getName() + " " + java.util.Arrays.deepToString(args));
    switch (m.getName()) {
      case "connect": return connectRet; case "reconnect": case "setTimeout": return 0;
      case "isPresent": return present; case "isTagUpToDate": return true;
      case "transceive": byte[] d=(byte[])args[1]; if (d[0]==9) { present=false; return trc.newInstance(2, null);} if (d[0]==8) return trc.newInstance(1, null); if (d[0]==7) return null; return trc.newInstance(0, new byte[]{1});
    }
    Class<?> r = m.getReturnType(); if (r==boolean.class) return false; if (r==int.class) return 0; return null; });
  Bundle ex = new Bundle(); ex.putShort("sak", (short)0); ex.putByteArray("atqa", new byte[]{0x44,0});
  Tag tag = (Tag) Tag.class.getConstructor(byte[].class, int[].class, Bundle[].class, int.class, long.class, itf).newInstance(new byte[]{1,2,3,4}, new int[]{1}, new Bundle[]{ex}, 7, 0L, svc);
  NfcA n = NfcA.get(tag);
  String[] steps = {"transceive1","connect","connect","transceive9","isConnected","connect","isConnected","transceive1","transceive8","transceive7","close","isConnected","transceive1","close","connect","setTimeout","connectFail"};
  for (String s : steps) { System.out.println("step " + s);
    try { switch (s) {
      case "transceive1": System.out.println("  -> " + java.util.Arrays.toString(n.transceive(new byte[]{1}))); break;
      case "transceive9": n.transceive(new byte[]{9}); break;
      case "transceive8": n.transceive(new byte[]{8}); break;
      case "transceive7": n.transceive(new byte[]{7}); break;
      case "connect": present = true; n.connect(); break;
      case "connectFail": n.close(); connectRet = -1; n.connect(); break;
      case "isConnected": System.out.println("  -> " + n.isConnected()); break;
      case "close": n.close(); break;
      case "setTimeout": n.setTimeout(50); break; }
    } catch (Throwable e) { System.out.println("  EX " + e); } }
 } }
