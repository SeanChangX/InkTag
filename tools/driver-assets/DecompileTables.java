import jadx.api.*; import java.io.File; import java.nio.file.*;
public class DecompileTables { public static void main(String[] a) throws Exception {
  JadxArgs args = new JadxArgs(); args.setInputFile(new File(a[0])); args.setOutDir(new File(a[1]));
  args.setSkipResources(true); args.setShowInconsistentCode(true); args.setReplaceConsts(false);
  try (JadxDecompiler d = new JadxDecompiler(args)) { d.load();
    for (JavaClass c : d.getClasses()) { String n = c.getFullName();
      boolean keep=false; for (int i=2;i<a.length;i++) if (n.startsWith(a[i])) keep=true; if(!keep) continue;
      Path p = Paths.get(a[1], n.replace('.','/')+".java"); Files.createDirectories(p.getParent());
      Files.writeString(p, c.getCode()); System.out.println(n); } } } }
