package com.portist.core

import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.TestInstance
import java.io.File
import java.net.ServerSocket
import java.time.LocalDate
import kotlin.test.*

/** يشغّل خادم المشروع نفسه (lib/core.js) على قاعدة بيانات في الذاكرة ويختبر التطبيق ضده */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
abstract class WithServer {
    private lateinit var proc: Process
    protected lateinit var url: String; private set
    protected var ses: Session? = null
    protected val api by lazy { Api(url) { ses?.token } }
    protected val p by lazy { Portist(api) { ses?.user } }

    protected fun userDoc(id: String, login: String, pw: String, admin: Boolean, perms: List<String>) =
        doc("id" to id, "name" to login, "user" to login, "salt" to "s$id", "hash" to sha256("s$id|$pw"), "admin" to admin, "perms" to perms, "active" to true)

    @BeforeAll fun up() = runBlocking {
        val port = ServerSocket(0).use { it.localPort }
        proc = ProcessBuilder("node", "tests/devserver.js").directory(File(System.getenv("PORTIST_REPO"))).apply { environment()["PORT"] = "$port"; environment()["FAKE_GOOGLE"] = "1"; redirectErrorStream(true) }.start()
        val r = proc.inputStream.bufferedReader()
        while (true) { val l = r.readLine() ?: error("server died"); if ("up" in l) break }
        url = "http://localhost:$port/api"
        api.call("usave", "pw" to "k", "user" to userDoc("u1", "boss", "secret", true, emptyList()))
        ses = p.login("boss", "secret")
        api.call("usave", "user" to userDoc("u2", "driver", "drive1", false, listOf("deliver")))
        Unit
    }
    @AfterAll fun down() { proc.destroy() }
    protected fun boss(b: suspend () -> Unit) = runBlocking { ses = null; ses = p.login("boss", "secret"); b() }
    protected suspend fun enter(login: String, pw: String) { ses = null; ses = p.login(login, pw) }
}

class ServerTest : WithServer() {
    @Test fun `wrong password and expired token`() {
        val saved = ses
        runBlocking {
            ses = null
            assertEquals("اسم الدخول أو كلمة السر غير صحيحة", assertFailsWith<ApiException> { p.login("boss", "nope") }.message)
            ses = Session("bad.token", saved!!.user, EMPTY)
            assertFailsWith<SessionExpired> { p.shipments() }
        }
        ses = saved
    }

    @Test fun `shipment lifecycle with warehouse, delivery, cash and photos`() = boss {
        val c = p.saveCustomer(doc("name" to "شركة النور", "phone" to "0555"), Customers(emptyMap()))
        assertEquals("C-0001", c.str("code"))
        val cus = Customers(p.kv("pst_cust")["pst_cust"]!!)
        assertEquals(c.str("id"), cus.find("شركه النور")!!.str("id"))
        assertFailsWith<ApiException> { p.saveCustomer(doc("name" to "شركة  النور"), cus) }

        val load = p.saveLoad(doc("cu" to "شركة النور", "rcN" to "أحمد", "goods" to "أقمشة", "lines" to listOf(doc("n" to "10", "u" to "كرتون", "l" to "50", "w" to "40", "h" to "30", "kg" to "120"))), cus, emptyMap())
        assertEquals("C-0001-001", load.str("code")); assertEquals(0.6, load.num("cbm"))
        p.addPhoto("WH", load.str("id"), "a.jpg", "AAAA", "AAAA")

        var sh = p.createShipment(doc("from" to "Istanbul", "to" to "Aden", "cur" to "$"))
        sh = p.loadIntoShipment(load, sh)
        assertEquals(1, p.photos(sh.str("code")).size); assertEquals(0, p.photos("WH").size)
        val wh = p.kv("pst_wh")["pst_wh"]!!
        assertEquals(sh.str("code"), loadedIn(wh[load.str("id")]!!, p.shipments()))
        val stale = sh
        sh = p.moveStage(sh, Stage.ARRIVED)
        assertFailsWith<ConflictException> { p.moveStage(stale, Stage.TRANSIT) }

        val cid = cargoOf(sh)[0].str("id"); val day = LocalDate.now().toString()
        assertFailsWith<ApiException> { p.deliver(sh.str("code"), cid, DeliveryInput(11.0, day, "", "", ""), "") }
        val (s1, n1) = p.deliver(sh.str("code"), cid, DeliveryInput(4.0, day, "علي", "", ""), "")
        assertEquals("DL-0001", n1); assertEquals(Stage.ARRIVED, stageOf(s1))
        val (_, n2) = p.deliver(s1.str("code"), cid, DeliveryInput(6.0, day, "علي", "", "", Cash(250.0, "$", "أبو سعيد")), "")
        assertEquals("DL-0002", n2)
        val srv = p.shipments()[sh.str("code")]!!
        assertEquals(Stage.SETTLING, stageOf(srv)); assertEquals(10.0, deliveredPk(cargoOf(srv)[0]))
        val cod = p.kv("pst_cod")["pst_cod"]!!.values.single()
        assertEquals(250.0, cod.num("amt")); assertEquals("car", cod.str("holder"))
        // المدير يملك صلاحية الوصولات، فيُنشأ وصل العميل مع التسليم: لا فاتورة على الحمولة، فالمبلغ رصيد له
        val rc = p.receipt(cod.str("rc")); assertEquals("شركة النور", rc.str("from")); assertEquals("0555", rc.str("phone")); assertEquals("DL-0002", rc.str("ref")); assertEquals(250.0, unallocated(rc)); assertEquals("قبضه الناقل: أبو سعيد", rc.str("notes"))
        assertFailsWith<ApiException> { p.removeCargo(srv, cid) }
    }

    @Test fun `removing warehouse cargo returns it with photos`() = boss {
        p.saveCustomer(doc("name" to "عميل الإرجاع", "code" to "RT-01"), Customers(p.kv("pst_cust")["pst_cust"]!!))
        val cus = Customers(p.kv("pst_cust")["pst_cust"]!!)
        val l = p.saveLoad(doc("cu" to "عميل الإرجاع", "rcN" to "x", "lines" to listOf(doc("n" to "2"))), cus, emptyMap())
        p.addPhoto("WH", l.str("id"), "a", "AAAA", "AAAA")
        val sh = p.loadIntoShipment(l, p.createShipment(EMPTY))
        p.removeCargo(sh, cargoOf(sh)[0].str("id"))
        assertNull(loadedIn(p.kv("pst_wh")["pst_wh"]!![l.str("id")]!!, p.shipments()))
        assertTrue(p.photos("WH").any { it.cid == l.str("id") })
    }

    @Test fun `payment updates invoice and unknown fields survive`() = boss {
        api.call("save", "code" to "PST-0100", "isNew" to true, "d" to doc("code" to "PST-0100", "rcv" to "زبون", "date" to "2026-12-01", "t" to 100.5, "cur" to "$", "st" to "sent", "zzz" to "keep"))
        suspend fun led() = Ledger(p.invoices(), Customers(emptyMap()))
        val a = led(); assertEquals(100.5, a.remaining(a.invoices["PST-0100"]!!))
        assertFailsWith<ApiException> { p.payInvoice(a.invoices["PST-0100"]!!, 200.0, "cash", "") }
        val no = p.payInvoice(a.invoices["PST-0100"]!!, 40.5, "cash", "").no
        val b = led(); val i = b.invoices["PST-0100"]!!
        assertEquals(60.0, b.remaining(i)); assertEquals(InvStatus.PARTIAL, b.status(i))
        p.payInvoice(i, 60.0, "transfer", "")
        val full = p.invoice("PST-0100")
        assertEquals("paid", full.str("st")); assertEquals("keep", full.str("zzz")); assertTrue(no in full.strs("rcs"))
        assertEquals("PST-0100", p.receipt(no).str("inv"))
    }

    @Test fun `driver sees only what the server allows`() = boss {
        val sh = p.createShipment(doc("costs" to listOf(doc("amt" to "5", "desc" to "x"))))
        val s2 = p.saveCargo(sh, doc("id" to newId("c"), "cust" to "س", "pk" to "3", "dl" to emptyList<Doc>()))
        ses = null; ses = p.login("driver", "drive1")
        assertFailsWith<ApiException> { p.invoices() }
        val mine = p.shipments()[sh.str("code")]!!
        assertFalse("costs" in mine)
        val (_, no) = p.deliver(mine.str("code"), cargoOf(s2)[0].str("id"), DeliveryInput(1.0, "2026-12-23", "", "", ""), "")
        ses = null; ses = p.login("boss", "secret")
        val after = p.shipments()[sh.str("code")]!!
        assertEquals(1, after.docs("costs").size, "costs must survive a driver save")
        assertEquals(no, cargoOf(after)[0].docs("dl")[0].str("no"))
    }

    @Test fun `tasks comments chat`() = boss {
        val u = p.staff().first { it.str("name") == "boss" }
        p.saveTask(doc("title" to "متابعة", "who" to u.str("id"), "due" to "2026-12-30"))
        val t = p.tasks(false).first { it.str("title") == "متابعة" }
        p.saveTask(doc("id" to t.str("id"), "st" to "done"))
        assertEquals("done", p.tasks(false).first { it.str("id") == t.str("id") }.str("st"))
        p.addComment("task", t.str("id"), "تم"); assertEquals("تم", p.comments("task", t.str("id")).single().str("body"))
        p.chats(); p.send("gen", "مرحبا"); assertEquals("مرحبا", p.messages("gen").last().str("b"))
        assertTrue(p.signature().isNotEmpty()); assertEquals(0L, p.inbox().long("ch"))
    }

    @Test fun rules() {
        assertEquals(1234.5, parseNum("١٬٢٣٤٫٥")); assertEquals(0.0, parseNum("abc"))
        val cs = Customers(mapOf("a" to doc("id" to "a", "name" to "س", "code" to "NR-09", "ts" to 5)))
        assertEquals("NR-10", cs.nextCode())
        val inv = mapOf("P1" to doc("code" to "P1", "t" to 100, "pd" to 10, "cur" to "$", "st" to "partial", "rcv" to "س", "ship" to "SH-1"), "C1" to doc("code" to "C1", "t" to -20, "st" to "sent", "note" to "cr", "ref" to "P1", "cur" to "$"))
        val l = Ledger(inv, cs); assertEquals(70.0, l.remaining(inv["P1"]!!)); assertEquals(70.0, Portal.remaining(doc("t" to 100, "pd" to 10, "cr" to 20)))
        val cargo = doc("id" to "k", "cust" to "س"); val sh = doc("code" to "SH-1", "cons" to listOf(cargo)); assertEquals(listOf("P1"), l.ofCargo(sh, cargo).map { it.str("code") }); assertEquals(mapOf("$" to 70.0), duesOf(sh, 0, l, emptyMap()).single().due)
        // إشعار دائن وحده على حمولة لا يجعلها مفوترة
        val only = Ledger(mapOf("C1" to inv.getValue("C1").with("rcv" to "س", "ship" to "SH-1")), cs); assertEquals(1, only.ofCargo(sh, cargo).size); assertTrue(duesOf(sh, 0, only, emptyMap()).isEmpty())
    }
}
