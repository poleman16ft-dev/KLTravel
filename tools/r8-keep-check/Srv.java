import com.icegreen.greenmail.util.*;
import javax.mail.*;
import javax.mail.internet.*;
public class Srv {
    public static void main(String[] a) throws Exception {
        GreenMail g = new GreenMail(new ServerSetup[]{ new ServerSetup(3143, "127.0.0.1", "imap"), new ServerSetup(3993, "127.0.0.1", "imaps"), new ServerSetup(3025, "127.0.0.1", "smtp") });
        g.start();
        g.setUser("kl@test.local", "kl@test.local", "pw");
        Session s = GreenMailUtil.getSession(ServerSetupTest.SMTP);
        MimeMessage m1 = new MimeMessage(s); m1.setFrom("flights@airline.example"); m1.setRecipients(Message.RecipientType.TO, "kl@test.local");
        m1.setSubject("Your flight confirmation ABC123");
        MimeMultipart alt = new MimeMultipart("alternative");
        MimeBodyPart t = new MimeBodyPart(); t.setText("Flight AA 1234 DFW-LAS Dec 4 08:15", "UTF-8");
        MimeBodyPart h = new MimeBodyPart(); h.setContent("<p>Flight <b>AA 1234</b></p>", "text/html; charset=UTF-8");
        alt.addBodyPart(t); alt.addBodyPart(h); m1.setContent(alt); m1.saveChanges();
        MimeMessage m2 = new MimeMessage(s); m2.setFrom("hotel@aria.example"); m2.setRecipients(Message.RecipientType.TO, "kl@test.local");
        m2.setSubject("Stay at Aria"); m2.setText("Check-in Dec 4"); m2.saveChanges();
        MimeMessage m3 = new MimeMessage(s); m3.setFrom("fwd@friend.example"); m3.setRecipients(Message.RecipientType.TO, "kl@test.local");
        m3.setSubject("Fwd: flight"); MimeMultipart mx = new MimeMultipart(); MimeBodyPart inner = new MimeBodyPart(); inner.setContent(m2, "message/rfc822"); mx.addBodyPart(inner); m3.setContent(mx); m3.saveChanges();
        g.getUserManager().getUser("kl@test.local").deliver(m1); g.getUserManager().getUser("kl@test.local").deliver(m2); g.getUserManager().getUser("kl@test.local").deliver(m3);
        System.out.println("READY"); System.out.flush();
        Thread.sleep(600000);
    }
}
