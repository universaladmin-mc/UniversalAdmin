package dev.universaladmin.modules.chat.protection.detect;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class AddressDetectorTest {

    private final AddressDetector detector = new AddressDetector(AllowedAddresses.NONE);

    @ParameterizedTest
    @ValueSource(strings = {
        // German
        "ok.dann machen wir das so", "ja.so geht das auch", "gut.at home bin ich", "warte...de rest kommt gleich", "hm.. com on",
        "ich bin z.B. in der Mine", "d.h. wir bauen morgen weiter, u.a. den Turm", "das kostet 3.50 oder 3,50", "Koordinaten 120.5 64.0 -200.25",
        "ich hab 1.000.000 Coins", "1.21.4 ist besser als 1.20.1", "Paper 1.21.11 läuft", "Version 26.3.1.2 ist da",
        "Treffen um 18.30 Uhr", "am 24.12. ist zu", "am 24.12.2026 ist zu", "geht net. des is net gut", "ja . net so schnell",
        "Kommst du?ja.ich komme", "schau in die config.yml", "die server.properties ändern", "latest.log schicken bitte",
        "ich hab es. im Lager", "Nice.gg", "gg.wp", "gutes Spiel.gg", "nice one.gg wp", "das war fun.echt jetzt", "team rot.live dabei",
        "mach einen Punkt.dann weiter", "der Punkt de ich meine", "das ist der Punkt", "auf den Punkt gebracht", "Punkt eins, Punkt zwei",
        "St.Pauli gewinnt", "Dr.Oetker Pizza", "i.d.R. klappt das", "usw.usf.", "10.000 Leute", "Seite 3.de rest ist egal",
        "Ich.bin.müde", "nein.nein.nein", "wer.wie.was", "1.2.3.4", "Liste: 1.2.3.4.5", "Update 1.21.4.1 kommt", "127.0.0.1", "192.168.178.1",
        "wir spielen auf 1.21.4", "kommt auf den Server.es ist lustig", "Komm auf den Turm.in 5 Minuten", "bin afk.bis später",
        // English
        "ok.then we do it", "look.at me", "yes.no.maybe", "yes. no/maybe", "it.is what it.is", "wait.for me", "come to my base.it is big",
        "join my team.we have cookies", "join us.at 5pm", "join me.in the nether", "go to the end.to fight the dragon", "e.g. diamonds, i.e. the blue ones",
        "will.i.am is here", "I have 3.5 stacks", "tps is 19.98", "it costs 1,000.50", "v1.21.11 is out", "java 21.0.2.13", "nice game.gg",
        "good server.gg", "well played.gg", "that was fun.live and learn", "no.way", "stop.it", "do.not.touch", "a.m. or p.m.?", "see u.s. time",
        "i made a dot on the map", "a red dot in the sky", "connect the dot net", "microsoft dot net", "asp.net is old", "java.net.SocketException: Connection reset",
        "java.io.IOException", "org.bukkit.plugin.java.JavaPlugin", "net.minecraft.server", "com.example.plugin", "main.py", "readme.md", "world.zip", "node.js",
        "use the .net framework", "hmm.", "...", ".", "!!!.!!!", "lol.lol", "x.y", "a.b.c", "1.5.2", "50.50 chance", "gg/wp", "and/or", "w/o", "http is a protocol",
        // A sentence that goes on without a space, although it says "join", "link" or "go to" somewhere.
        "join bitte.team rot braucht leute", "link kommt gleich.game startet um 8", "kommt auf spawn.shop ist offen", "go to spawn.shop is on the left",
        "wer kommt auf dc.live event startet", "check out my base.pink house at spawn", "kommt auf hubble.shop ist offen", "kommt auf die insel.live wirds lustig", "visit my island.fun for all", "bin im discord, gg/gut gespielt",
        // Endings that are words, in several languages.
        "gracias.de nada", "merci.de rien", "ok.si vamos", "va bene.si va", "ciao.io sono marco", "salut.au revoir", "oui.il est la", "ist kaputt.li ist auch",
        "bis gleich.gl hf", "ok.gd", "wohne in köln.berlin ist mir zu groß", "sorry.tk war keine absicht", "ok.de server lagt", "das ist alles.lt wiki geht das",
        "привет.ее нет дома", "все.ее дом там", "был сом.сом уплыл",
        // Endings that are also what people call a country, or "nicht" in half of Germany.
        "das tat weh.au", "from.uk or us?", "where are you from.uk?", "what region.eu or na", "moment.ch komme gleich", "muss los.gr",
        "bis dann.gr an alle", "he is in london.uk is far away", "siema.pl serwer?", "warschau.pl ist schön", "er kommt aus zürich.ch fährt er oft hin",
        "funktioniert.net schlecht", "gefällt mir hier.net so gut", "die farm ist riesig.net schlecht", "vamos.de una vez", "klaar.de server is weer online",
        "kommt auf insel.fun für alle", "join clan.best clan on the server", "wer spielt beispiel.io",
        // Four numbers without a word about a server.
        "koords 100.64.200.70", "kaufe 100.200.50.25 stück", "preise: 99.150.200.250", "treffen bei 100 . 64 . 200 . 70",
        // Versions of Bedrock.
        "ich spiele auf der 1.21.93.1", "bedrock 1.21.132.3 ist da", "minecraft 26.10.132.3", "ip 1.21.60.10",
        // Slashes, colons and numbers that prove nothing.
        "Hallo. DE/EN?", "Sucht noch wer. ch/de/at egal", "deutsch,de/en geht", "sprachen? deutsch.de/en geht beides", "Runde 1.team/2.team", "die 1.top/2.top kisten",
        "nice.gg/wp", "well played.gg/ez", "discord. gg/wp", "Meine base.at: 1200 64 300", "base.at:1200 64 300", "Kasse.in: 5000 coins",
        "wir sind bei aternos. me too", "main.rs kompiliert nicht", "script.pl", "socket.io ist kaputt",
        "the.quick.brown.fox", "so.many.dots", "me.too", "we won.so good", "Ok. Com on guys", "I like it. net worth", "well. io is a moon",
    })
    void leavesNormalMessagesAlone(String message) {
        assertEquals(List.of(), find(message), message);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "besucht example.com|example.com",
        "example.de ist besser|example.de",
        "EXAMPLE.COM|EXAMPLE.COM",
        "https://example.com/shop?a=1 jetzt|https://example.com/shop?a=1",
        "schaut auf https://example.com/shop, lohnt sich!|https://example.com/shop",
        "http://foo.unknownending/x|http://foo.unknownending/x",
        "www.example.irgendwas|www.example.irgendwas",
        "play.example.net|play.example.net",
        "play.example.gg|play.example.gg",
        "mc.beispiel.fun|mc.beispiel.fun",
        "example.co.uk|example.co.uk",
        "example . com|example . com",
        "example .com|example .com",
        "example. com|example. com",
        "example(dot)com|example(dot)com",
        "example [dot] com|example [dot] com",
        "example (punkt) de|example (punkt) de",
        "example {.} com|example {.} com",
        "example(.)gg|example(.)gg",
        "example dot com|example dot com",
        "beispiel punkt de|beispiel punkt de",
        "play dot example dot org|play dot example dot org",
        "e x a m p l e . c o m|e x a m p l e . c o m",
        "e x a m p l e . g g|e x a m p l e . g g",
        "example。com|example。com",
        "ｅｘａｍｐｌｅ．ｃｏｍ|ｅｘａｍｐｌｅ．ｃｏｍ",
        "ехаmрlе.com|ехаmрlе.com",
        "ᴇxᴀᴍᴘʟᴇ.ᴄᴏᴍ|ᴇxᴀᴍᴘʟᴇ.ᴄᴏᴍ",
        "exa\u200Bmple.c\u200Bom|exa\u200Bmple.c\u200Bom",
        "discord.gg/abcDEF|discord.gg/abcDEF",
        "discord . gg/abcdef|discord . gg/abcdef",
        "discord gg/abcdef|discord gg/abcdef",
        "kommt: .gg/abcdef|gg/abcdef",
        "discord.com/invite/abc|discord.com/invite/abc",
        "t.me/meinkanal|t.me/meinkanal",
        "join example.gg now|example.gg",
        "komm auf beispiel.live jetzt|beispiel.live",
        "join example.me|example.me",
        "ip: beispiel.at!|beispiel.at",
        "beispiel.at:25565|beispiel.at:25565",
        "example.fun:25566 kommt alle|example.fun:25566",
        "93.184.216.34|93.184.216.34",
        "93.184.216.34:25565|93.184.216.34:25565",
        "93 . 184 . 216 . 34|93 . 184 . 216 . 34",
        "93(dot)184(dot)216(dot)34|93(dot)184(dot)216(dot)34",
        "ip 5.9.12.30|5.9.12.30",
        "5.9.12.30:25565|5.9.12.30:25565",
        "join example,com|example,com",
        // Endings that are words, where the sentence ends or somebody says that it is an address.
        "beispiel.tk|beispiel.tk",
        "mein server: beispiel.li!|beispiel.li",
        "join beispiel.tk now|beispiel.tk",
        "beispielcraft.tk kommt alle|beispielcraft.tk",
        "kommt alle auf beispiel.live|beispiel.live",
        "ip vom server ist beispiel.fun|beispiel.fun",
        "joint auf unseren neuen server beispiel.world|beispiel.world",
        "beispiel.fun: 25565|beispiel.fun: 25565",
        "beispiel.de/en|beispiel.de/en",
        "play.shop.com|play.shop.com",
        "unser server beispiel.ch hat offen|beispiel.ch",
        "beispiel.ch|beispiel.ch",
        "beispiel.eu join now|beispiel.eu",
        "beispielcraft.eu ist offen|beispielcraft.eu",
        "spiel.beispiel.ch ist offen|spiel.beispiel.ch",
        "beispiel.eu/vote bitte|beispiel.eu/vote",
        "beispiel.net ist besser|beispiel.net",
        // Four numbers with one, or all by themselves.
        "203.0.113.5|203.0.113.5",
        "mein server 203.0.113.5|203.0.113.5",
        "203.0.113.5 port 25570|203.0.113.5",
        "spielt mit auf 203.0.113.5|203.0.113.5",
        "203(.)0(.)113(.)5 ist besser|203(.)0(.)113(.)5",
        // Where every address is a server.
        "beispiel.aternos.me|beispiel.aternos.me",
        "beispiel.aternos.me ist offen|beispiel.aternos.me",
        "beispiel . aternos . me|beispiel . aternos . me",
        "beispiel.minehut.gg best smp|beispiel.minehut.gg",
        "beispiel.exaroton.me|beispiel.exaroton.me",
        "beispiel.falixsrv.me|beispiel.falixsrv.me",
        "ab-cd.at.ply.gg:12345|ab-cd.at.ply.gg:12345",
        // Invites with spaces.
        "discord . gg / abcdef|discord . gg / abcdef",
        "discord.gg / abcdef|discord.gg / abcdef",
        "discord. gg/abcdef|discord. gg/abcdef",
        "discord.gg/ abcdef|discord.gg/ abcdef",
        "dc gg / abcdef|dc gg / abcdef",
    })
    void findsAddressesAndTheirDisguises(String message, String expected) {
        List<AddressDetector.Address> found = find(message);
        assertEquals(1, found.size(), message + " -> " + found);
        assertEquals(expected, found.getFirst().span().of(message));
    }

    @Test
    void namesWhatItFoundReadably() {
        assertEquals("example.com:25565", find("Example (dot) COM:25565").getFirst().text());
        assertEquals("discord.gg/abc", find("discord gg/abc").getFirst().text());
        assertEquals("discord.gg/abc", find("discord . gg / abc").getFirst().text());
    }

    @Test
    void findsEveryAddressOfAMessage() {
        assertEquals(List.of("other.net", "example.com"),
                find("example.com oder other.net").stream().map(AddressDetector.Address::text).sorted((a, b) -> b.compareTo(a)).toList());
    }

    @Test
    void allowedAddressesCoverSubdomainsAndTheirPages() {
        AddressDetector mine = new AddressDetector(AllowedAddresses.of(
                List.of("https://www.example.com/", "discord.gg/myserver", "93.184.216.34", "*.beispiel.de")));
        for (String message : List.of("example.com", "play.example.com:25565", "https://example.com/shop", "example . com", "EXAMPLE(dot)com",
                "discord.gg/myserver", "discord.gg/MyServer!", "discord . gg / myserver", "93.184.216.34:25565", "map.beispiel.de")) {
            assertEquals(List.of(), mine.find(FoldedText.of(message)), message);
        }
        for (String message : List.of("notexample.com", "example.com.evil.net", "discord.gg/other", "discord.gg/myserver2", "93.184.216.35")) {
            assertFalse(mine.find(FoldedText.of(message)).isEmpty(), message);
        }
    }

    @Test
    void staysFastWithNastyInput() {
        List<String> nasty = List.of("a.".repeat(5000), ". ".repeat(5000), "a . ".repeat(3000), "1.".repeat(5000), "(dot)".repeat(3000),
                "a dot ".repeat(2000), "www.".repeat(3000), "http://".repeat(2000), "gg/".repeat(4000), "join ".repeat(1000) + "a.gg ".repeat(1000),
                "com.".repeat(4000), "é.".repeat(4000), "x ".repeat(6000), "255.".repeat(3000), "a,".repeat(5000));
        assertTimeoutPreemptively(Duration.ofSeconds(5), () -> nasty.forEach(this::find));
    }

    private List<AddressDetector.Address> find(String message) {
        return detector.find(FoldedText.of(message));
    }
}
