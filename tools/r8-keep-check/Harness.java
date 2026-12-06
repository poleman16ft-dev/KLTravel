import java.io.*;
import java.nio.file.*;
import java.util.*;
import javax.mail.*;
import javax.mail.internet.*;
import com.google.crypto.tink.*;
import com.google.crypto.tink.aead.AeadConfig;
import com.google.crypto.tink.daead.DeterministicAeadConfig;

/** Does what KL Travel does with javax.mail (ImapClient) and Tink (EncryptedSharedPreferences), so it can be run
 *  after R8 to prove the keep rules are enough. */
public class Harness {
    public static void main(String[] a) throws Exception {
        if (a[0].equals("mail")) mail(a[1], Integer.parseInt(a[2]), Boolean.parseBoolean(a[3]));
        else tink(a[1], a[2]);
    }

    static void mail(String host, int port, boolean ssl) throws Exception {
        String proto = ssl ? "imaps" : "imap";
        Properties p = new Properties();
        p.put("mail.store.protocol", proto); p.put("mail." + proto + ".peek", "true");
        p.put("mail." + proto + ".ssl.trust", "*"); if (ssl) p.put("mail." + proto + ".ssl.enable", "true");
        Store store = Session.getInstance(p).getStore(proto);
        store.connect(host, port, "kl@test.local", "pw");
        Folder[] all = store.getDefaultFolder().list("*");
        StringBuilder names = new StringBuilder(); for (Folder f : all) names.append(f.getFullName()).append(' ');
        Folder f = store.getFolder("INBOX"); f.open(Folder.READ_ONLY);
        Message[] msgs = f.getMessages(1, f.getMessageCount());
        FetchProfile fp = new FetchProfile(); fp.add(FetchProfile.Item.ENVELOPE); f.fetch(msgs, fp);
        Message[] found = f.search(new javax.mail.search.OrTerm(new javax.mail.search.SearchTerm[]{
            new javax.mail.search.SubjectTerm("flight"), new javax.mail.search.FromStringTerm("flight"), new javax.mail.search.BodyTerm("flight")}));
        for (Message m : msgs) {
            String body = text(m);
            System.out.println("MSG subject=" + m.getSubject() + " from=" + ((InternetAddress) m.getFrom()[0]).getAddress()
                + " id=" + ((MimeMessage) m).getMessageID() + " date=" + (m.getSentDate() != null) + " body=" + body.replace('\n', ' ').trim());
        }
        System.out.println("FOLDERS " + names.toString().trim() + " SEARCH " + found.length);
        f.close(false); store.close();
    }

    static String text(Part p) throws Exception {
        if (p.isMimeType("text/plain")) return (String) p.getContent();
        if (p.isMimeType("multipart/*")) {
            Multipart mp = (Multipart) p.getContent(); StringBuilder sb = new StringBuilder();
            for (int i = 0; i < mp.getCount(); i++) sb.append(text(mp.getBodyPart(i))).append('|');
            return sb.toString();
        }
        if (p.isMimeType("text/html")) return "HTML:" + ((String) p.getContent()).length();
        if (p.isMimeType("message/rfc822")) return "MSG:" + text((Message) p.getContent());
        return "?" + p.getContentType();
    }

    /** write: make keysets and ciphertexts in [dir]; read: read another build's keysets and decrypt its ciphertexts. */
    static void tink(String mode, String dir) throws Exception {
        AeadConfig.register(); DeterministicAeadConfig.register();
        Path d = Paths.get(dir);
        byte[] msg = "kl-travel secret 🔐".getBytes("UTF-8"), ad = "prefs".getBytes();
        if (mode.equals("write")) {
            Files.createDirectories(d);
            KeysetHandle gcm = KeysetHandle.generateNew(KeyTemplates.get("AES256_GCM"));
            KeysetHandle siv = KeysetHandle.generateNew(KeyTemplates.get("AES256_SIV"));
            ByteArrayOutputStream b1 = new ByteArrayOutputStream(), b2 = new ByteArrayOutputStream(), j = new ByteArrayOutputStream();
            CleartextKeysetHandle.write(gcm, BinaryKeysetWriter.withOutputStream(b1));
            CleartextKeysetHandle.write(siv, BinaryKeysetWriter.withOutputStream(b2));
            CleartextKeysetHandle.write(gcm, JsonKeysetWriter.withOutputStream(j));
            Files.write(d.resolve("gcm.keyset"), b1.toByteArray()); Files.write(d.resolve("siv.keyset"), b2.toByteArray());
            Files.write(d.resolve("gcm.json"), j.toByteArray());
            Files.write(d.resolve("gcm.ct"), gcm.getPrimitive(Aead.class).encrypt(msg, ad));
            Files.write(d.resolve("siv.ct"), siv.getPrimitive(DeterministicAead.class).encryptDeterministically(msg, ad));
            System.out.println("TINK wrote keysets=" + gcm.getKeysetInfo().getKeyInfoCount() + "," + siv.getKeysetInfo().getKeyInfoCount());
        } else {
            KeysetHandle gcm = CleartextKeysetHandle.read(BinaryKeysetReader.withBytes(Files.readAllBytes(d.resolve("gcm.keyset"))));
            KeysetHandle siv = CleartextKeysetHandle.read(BinaryKeysetReader.withBytes(Files.readAllBytes(d.resolve("siv.keyset"))));
            KeysetHandle gj = CleartextKeysetHandle.read(JsonKeysetReader.withBytes(Files.readAllBytes(d.resolve("gcm.json"))));
            String a1 = new String(gcm.getPrimitive(Aead.class).decrypt(Files.readAllBytes(d.resolve("gcm.ct")), ad), "UTF-8");
            String a2 = new String(siv.getPrimitive(DeterministicAead.class).decryptDeterministically(Files.readAllBytes(d.resolve("siv.ct")), ad), "UTF-8");
            String a3 = new String(gj.getPrimitive(Aead.class).decrypt(Files.readAllBytes(d.resolve("gcm.ct")), ad), "UTF-8");
            boolean ok = a1.equals(new String(msg, "UTF-8")) && a2.equals(a1) && a3.equals(a1);
            System.out.println("TINK read " + (ok ? "OK" : "MISMATCH") + " keyType=" + gcm.getKeysetInfo().getKeyInfo(0).getTypeUrl());
            if (!ok) System.exit(3);
        }
    }
}
