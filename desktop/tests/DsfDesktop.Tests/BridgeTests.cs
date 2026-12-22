using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using System.Net;
using System.Net.Security;
using System.Net.Sockets;
using System.Security.Cryptography.X509Certificates;
using System.Text;
using System.Threading;
using DsfDesktop.Bridge;
using DsfDesktop.GameLog;
using DsfDesktop.Pairing;
using DsfDesktop.Sunshine;
using DsfDesktop.Wow;

namespace DsfDesktop.Tests
{
    sealed class FakeHost : IBridgeHost, IDisposable
    {
        public readonly Tmp T = new Tmp();
        public PairingCodes Codes { get; } = new PairingCodes();
        public DeviceStore Devices { get; }
        public readonly List<string> Pins = new List<string>();
        public string StreamPairResult;   // null = the Sunshine side succeeds
        public string SunWhy = "";        // the PC can't stream: the Thor's reason ("pc busy: another Sunshine")
        public string InputWhy = "";      // the Thor's taps can't reach WoW (WowInput.ThorWhy; "" = no wow.input_why)
        public volatile int[] Mode;       // the Thor's stream_mode
        public void StreamMode(int w, int h, int fps) { Mode = new[] { w, h, fps }; }
        public int HostChecks;
        public int PcTests, ScreenRetries;
        public void ScreenRetry() { ScreenRetries++; }
        public volatile int WowRetries;
        public void WowRetry() { WowRetries++; }
        public int PatchCancels;
        public void PatchCancel() { PatchCancels++; }
        public Dictionary<string, object> PcTest()
        {
            PcTests++;
            var r = new PcTestResult { At = DateTime.Now, Screen = "own", ScreenLine = "Own virtual screen 1920x1080@120", ScreenHz = 120, Pad = "vigem" };
            r.Steps.Add(new TestStep { Id = "ports", Name = "Ports", State = TestState.Pass, Line = "All 6 ready (base 52989)" });
            return r.ToMessage();
        }
        public Dictionary<string, object> HostCheck()
        {
            HostChecks++;
            return new Dictionary<string, object> { ["t"] = "ignored", ["state"] = "restarting", ["sunshine"] = new Dictionary<string, object> { ["http_port"] = 53989 } };
        }
        public FakeHost() { Devices = new DeviceStore(T.P("devices.json")); }
        public Dictionary<string, object> Info()
        {
            var d = new Dictionary<string, object>
            {
                ["host_id"] = "0123456789abcdef0123456789abcdef", ["pc_name"] = "TESTPC",
                ["sunshine"] = new Dictionary<string, object> { ["running"] = true, ["http_port"] = 52989, ["https_port"] = 52984, ["why"] = SunWhy },
            };
            if (InputWhy.Length > 0) d["wow"] = new Dictionary<string, object> { ["input"] = "elevated", ["input_why"] = InputWhy };
            return d;
        }
        public void StreamPair(string deviceId, string name, string pin, string peerIp, Action<string> done)
        {
            lock (Pins) Pins.Add(pin);
            ThreadPool.QueueUserWorkItem(_ => done(StreamPairResult));
        }
        /// <summary>the last login_file's game account (fake data only)</summary>
        public volatile string AccountList = "(none)";
        public volatile int LoginFiles;
        public void LoginFile(string email, string password, string accountList) { AccountList = accountList; LoginFiles++; }
        public Dictionary<string, object> BnetReady() => new Dictionary<string, object> { ["ok"] = false, ["why"] = "no sign-in window" };
        public Dictionary<string, object> Focus() => new Dictionary<string, object> { ["ok"] = false, ["why"] = "WoW isn't running" };
        public Dictionary<string, object> AddonsStatus() => new Dictionary<string, object> { ["state"] = "current" };
        public Dictionary<string, object> AddonsInstall() => new Dictionary<string, object> { ["state"] = "current", ["result"] = "ok" };
        public volatile string SvAcct; public volatile int SvWrites;
        public Dictionary<string, object> SvRead(string acctHash)
        {
            SvAcct = acctHash;
            return new Dictionary<string, object> { ["state"] = "ok", ["files"] = new List<Dictionary<string, object>>() };
        }
        public Dictionary<string, object> SvWrite(string acctHash, List<Dictionary<string, object>> docs)
        {
            SvWrites += docs.Count;
            return new Dictionary<string, object> { ["results"] = docs.Select(d => new Dictionary<string, object> { ["var"] = d.Str("var"), ["state"] = "written" }).ToList() };
        }
        public volatile int EndSessions; public volatile bool EndAsked;
        public Dictionary<string, object> EndSession(bool quitAsked)
        {
            EndAsked = quitAsked; EndSessions++;
            return new Dictionary<string, object> { ["wow"] = "closed", ["put_back"] = true, ["why"] = "" };
        }
        public volatile int AddonsWants, AddonFiles;
        public void AddonsWant(Dictionary<string, object> m, BridgeSession session) { AddonsWants++; }
        public void AddonFile(Dictionary<string, object> m) { AddonFiles++; }
        public volatile int PadClicks, PsReads, PsWrites, PadSpots;
        public void PadSpot(Dictionary<string, object> m, string deviceId) { PadSpots++; }
        public void PadClick(Dictionary<string, object> m, Action<Dictionary<string, object>> done)
        { PadClicks++; done(new Dictionary<string, object> { ["id"] = m.Long("id"), ["state"] = "done", ["n"] = 1, ["mode"] = "post" }); }
        public Dictionary<string, object> PsRead(string acctHash) { PsReads++; return new Dictionary<string, object> { ["state"] = "none", ["why"] = "test" }; }
        public Dictionary<string, object> PsWrite(string acctHash, List<Dictionary<string, object>> docs)
        { PsWrites += docs.Count; return new Dictionary<string, object> { ["results"] = new object[0] }; }
        public void Dispose() => T.Dispose();
    }

    /// <summary>a test client: TCP (+ TLS when asked, recording the server's fingerprint), the upgrade by hand, then WsConn</summary>
    sealed class Client : IDisposable
    {
        readonly TcpClient tcp;
        public WsConn Ws;
        public string HandshakeStatus;
        public string SeenFingerprint;

        public Client(int port, bool tls = false, string origin = null, string path = "/v1/ws")
        {
            tcp = new TcpClient();
            tcp.Connect(IPAddress.Loopback, port);
            Stream ns = tcp.GetStream();
            ns.ReadTimeout = 8000;
            if (tls)
            {
                var ssl = new SslStream(ns, false, (s, cert, chain, errs) => { SeenFingerprint = BridgeCert.Fingerprint(cert); return true; });
                ssl.AuthenticateAsClient("dsforever");
                ns = ssl;
            }
            var key = Convert.ToBase64String(Crypto.RandomBytes(16));
            var req = "GET " + path + " HTTP/1.1\r\nHost: 127.0.0.1:" + port + "\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Key: " + key +
                      "\r\nSec-WebSocket-Version: 13\r\n" + (origin != null ? "Origin: " + origin + "\r\n" : "") + "\r\n";
            var b = Encoding.ASCII.GetBytes(req);
            ns.Write(b, 0, b.Length);
            ns.Flush();
            var head = new StringBuilder();
            try { while (!head.ToString().EndsWith("\r\n\r\n")) { int c = ns.ReadByte(); if (c < 0) break; head.Append((char)c); } }
            catch (IOException) { }
            HandshakeStatus = head.Length > 0 ? head.ToString().Split('\r')[0] : "(closed)";
            if (HandshakeStatus.Contains("101"))
            {
                A.True(head.ToString().Contains("Sec-WebSocket-Accept: " + WsConn.AcceptKey(key)), "accept key");
                Ws = new WsConn(ns, isClient: true);
            }
        }

        public void Send(Dictionary<string, object> m) => Ws.SendText(Json.Write(m));
        public Dictionary<string, object> Next() { var t = Ws.ReadText(); return t == null ? null : Json.ReadObject(t); }

        /// <summary>messages until one of type t (the ones before it are returned too)</summary>
        public List<Dictionary<string, object>> Until(string t)
        {
            var all = new List<Dictionary<string, object>>();
            while (true)
            {
                var m = Next();
                if (m == null) throw new AssertFailed("closed before '" + t + "' (" + string.Join(",", all.Select(x => x.Str("t"))) + ")");
                all.Add(m);
                if (m.Str("t") == t) return all;
            }
        }

        public void Dispose() { try { tcp.Close(); } catch (Exception) { } }
    }

    public static class BridgeTests
    {
        static X509Certificate2 cert;
        static readonly Tmp CertDir = new Tmp();
        static X509Certificate2 Cert() => cert ?? (cert = BridgeCert.LoadOrCreate(CertDir.Dir, "test"));

        internal static BridgeServer Start(FakeHost h)
        {
            var s = new BridgeServer(h, Cert(), 0, IPAddress.Loopback) { WrongCodeDelay = TimeSpan.Zero };
            s.Start();
            return s;
        }

        /// <summary>the Thor's side of section 3 on an open client; returns pair_ok</summary>
        internal static Dictionary<string, object> Pair(Client c, FakeHost h, string deviceId, bool stream = true)
        {
            c.Send(new Dictionary<string, object> { ["t"] = "pair_hello", ["proto"] = 1, ["device_id"] = deviceId, ["name"] = "AYN Thor", ["stream"] = stream });
            var ch = c.Next();
            A.Eq("pair_challenge", ch.Str("t"));
            c.Send(new Dictionary<string, object> { ["t"] = "pair_proof", ["proof"] = PairingCodes.Proof(h.Codes.Current, ch.Str("nonce"), deviceId) });
            var ok = c.Next();
            A.Eq("pair_ok", ok.Str("t"), Json.Write(ok));
            return ok;
        }

        static Dictionary<string, object> Hello(string id, string token) => new Dictionary<string, object> { ["t"] = "hello", ["proto"] = 1, ["device_id"] = id, ["token"] = token };

        [Test]
        public static void ABridgeSocketIsNeverHandedToAChildProcess()
        {
            // issue #414: a sunshine.exe stuck on its way out kept the bridge port, because it had inherited Desktop's listener.
            // A child started the way SunshineHost starts sunshine.exe (redirected output = every inheritable handle passed on)
            // must not keep the port once the bridge stops.
            using (var h = new FakeHost())
            {
                var s = new BridgeServer(h, null, 0, IPAddress.Loopback);
                s.Start();
                int port = s.Port;
                var psi = new System.Diagnostics.ProcessStartInfo("ping.exe", "-n 6 127.0.0.1")
                    { UseShellExecute = false, CreateNoWindow = true, RedirectStandardOutput = true, RedirectStandardError = true };
                using (var child = System.Diagnostics.Process.Start(psi))
                {
                    try
                    {
                        s.Stop();
                        Thread.Sleep(100);
                        A.False(child.HasExited, "the child still runs");
                        var again = new TcpListener(IPAddress.Loopback, port);
                        again.Start();       // throws "address in use" while a child holds the old listener
                        again.Stop();
                    }
                    finally { try { child.Kill(); } catch (Exception) { } }
                }
            }
        }

        [Test]
        public static void SocketsAreMarkedNotInheritable()
        {
            using (var sock = new Socket(AddressFamily.InterNetwork, SocketType.Stream, ProtocolType.Tcp))
            {
                A.True(SocketHandles.Inheritable(sock), ".NET Framework makes sockets inheritable (the reason for this fix)");
                A.True(SocketHandles.KeepToSelf(sock));
                A.False(SocketHandles.Inheritable(sock));
            }
            A.False(SocketHandles.KeepToSelf(null));
        }

        [Test]
        public static void WelcomeAndInfoCarryThePcsClock()
        {
            // issue #414: the Thor moves the documents' stamps onto its own clock with it (PcClock)
            using (var h = new FakeHost())
            using (var s = Start(h))
            using (var wc = new WebClient())
            {
                long before = WcbAssembler.GameTimeOf(DateTime.Now);
                var info = Json.ReadObject(wc.DownloadString("http://127.0.0.1:" + s.Port + "/v1/info"));
                long after = WcbAssembler.GameTimeOf(DateTime.Now);
                long now = info.Long("gt_now");
                A.True(now >= before && now <= after, "gt_now " + now + " between " + before + " and " + after);
                var token = h.Devices.Issue("thor-1", "Thor");
                using (var c = new Client(s.Port))
                {
                    c.Send(Hello("thor-1", token));
                    var w = c.Until("welcome").Last();
                    A.True(Math.Abs(w.Long("gt_now") - WcbAssembler.GameTimeOf(DateTime.Now)) < 5000, "the welcome's clock is now");
                }
            }
        }

        [Test]
        public static void CertificateIsKeptAndFingerprinted()
        {
            using (var t = new Tmp())
            {
                var a = BridgeCert.LoadOrCreate(t.Dir, "x");
                var b = BridgeCert.LoadOrCreate(t.Dir, "x");
                A.Eq(BridgeCert.Fingerprint(a), BridgeCert.Fingerprint(b), "made once, then reused (the Thor pins it)");
                A.Eq(64, BridgeCert.Fingerprint(a).Length);
                A.True(a.HasPrivateKey);
            }
        }

        [Test]
        public static void InfoEndpointPlainAndTls()
        {
            using (var h = new FakeHost())
            using (var s = Start(h))
            using (var wc = new WebClient())
            {
                var info = Json.ReadObject(wc.DownloadString("http://127.0.0.1:" + s.Port + "/v1/info"));
                A.Eq("info", info.Str("t"));
                A.Eq(1L, info.Long("proto"));
                A.Eq("TESTPC", info.Str("pc_name"));
                A.Eq((long)s.Port, info.Long("bridge_port"));
                A.True(info.Bool("tls"));
                A.Eq(s.Fingerprint, info.Str("fp"));
                A.True(wc.DownloadString("http://127.0.0.1:" + s.Port + "/test").Contains("DS Forever bridge test"), "test page on loopback");
                ServicePointManager.ServerCertificateValidationCallback = (o, c, ch, e) => true;
                try { A.Eq("TESTPC", Json.ReadObject(wc.DownloadString("https://127.0.0.1:" + s.Port + "/v1/info")).Str("pc_name"), "the same over TLS"); }
                finally { ServicePointManager.ServerCertificateValidationCallback = null; }
            }
        }

        [Test]
        public static void PairByCodeThenDocsFlow()
        {
            using (var h = new FakeHost())
            using (var s = Start(h))
            using (var c = new Client(s.Port))
            {
                var code = h.Codes.Current;
                var ok = Pair(c, h, "thor-1");
                A.True(h.Devices.Validate("thor-1", ok.Str("token")), "the token works");
                A.Eq(43, ok.Str("token").Length, "32 bytes, base64url without padding");
                var pin = ok.Str("moonlight_pin");
                A.Eq(4, pin.Length);
                A.Eq("0123456789abcdef0123456789abcdef", ok.Str("host_id"));
                A.Eq(52989L, ((Dictionary<string, object>)ok["sunshine"]).Long("http_port"));
                A.True(h.Codes.Current != code, "the code is used up");
                var msgs = c.Until("pair_stream");
                A.Eq("welcome", msgs[0].Str("t"));
                A.Eq("thor-1", msgs[0].Str("device_id"));
                A.True(msgs.Any(m => m.Str("t") == "backlog_end"));
                A.True(msgs.Last().Bool("ok"));
                lock (h.Pins) A.Eq(pin, h.Pins.Single(), "Sunshine got the same PIN the device got");
                A.True(h.Devices.All().Single().StreamPaired);

                s.PublishDoc(new LogEvent { Kind = LogEventKind.Doc, Seq = 5, GameTime = 123, Text = "{\"t\":\"pos\"}" });
                var doc = c.Until("doc").Last();
                A.Eq("{\"t\":\"pos\"}", doc.Str("doc"));
                A.Eq(5L, doc.Long("seq"));
                A.Eq(123L, doc.Long("gt"));
            }
        }

        /// <summary>another Sunshine holds the GameStream ports: right after the welcome the Thor's status line says so</summary>
        [Test]
        public static void WelcomeSaysThePcIsBusy()
        {
            using (var h = new FakeHost { SunWhy = "pc busy: another Sunshine" })
            using (var s = Start(h))
            using (var c = new Client(s.Port))
            {
                Pair(c, h, "thor-busy", stream: false);
                var msgs = c.Until("status");
                A.Eq("welcome", msgs[0].Str("t"));
                A.Eq("pc busy: another Sunshine", ((Dictionary<string, object>)msgs[0]["sunshine"]).Str("why"));
                A.Eq("pc busy: another Sunshine", msgs.Last().Str("text"));
            }
            using (var h = new FakeHost())
            using (var s = Start(h))
            using (var c = new Client(s.Port))
            {
                Pair(c, h, "thor-fine", stream: false);
                var msgs = c.Until("backlog_end");
                A.False(msgs.Any(m => m.Str("t") == "status"), "no status when the PC is fine");
                s.Publish(new Dictionary<string, object> { ["t"] = "ping_marker" });
                A.Eq("ping_marker", c.Next().Str("t"), "nothing queued between backlog_end and the next message");
            }
        }

        /// <summary>issues #304 / #357: WoW run as administrator (or not filling the streamed monitor): right after the welcome the Thor's
        /// status line says why its taps miss, before the PC-busy line when both apply</summary>
        [Test]
        public static void WelcomeSaysWhyTheThorsTapsMiss()
        {
            var why = WowInput.ThorWhy(WowInput.Elevated);
            using (var h = new FakeHost { InputWhy = why })
            using (var s = Start(h))
            using (var c = new Client(s.Port))
            {
                Pair(c, h, "thor-input", stream: false);
                var msgs = c.Until("status");
                A.Eq("welcome", msgs[0].Str("t"));
                A.Eq("elevated", ((Dictionary<string, object>)msgs[0]["wow"]).Str("input"));
                A.Eq(why, msgs.Last().Str("text"));
            }
            using (var h = new FakeHost { InputWhy = why, SunWhy = "pc busy: another Sunshine" })
            using (var s = Start(h))
            using (var c = new Client(s.Port))
            {
                Pair(c, h, "thor-both", stream: false);
                var first = c.Until("status");
                A.Eq(why, first.Last().Str("text"));
                var second = c.Next();
                A.Eq("status", second.Str("t"));
                A.Eq("pc busy: another Sunshine", second.Str("text"), "the PC-busy line is the last one shown");
            }
        }

        [Test]
        public static void PairingOverTlsPinsTheAdvertisedCertificate()
        {
            using (var h = new FakeHost())
            using (var s = Start(h))
            using (var c = new Client(s.Port, tls: true))
            {
                A.Eq(s.Fingerprint, c.SeenFingerprint, "what the TXT fp says is what TLS shows");
                var ok = Pair(c, h, "thor-tls", stream: false);
                A.Eq(s.Fingerprint, ok.Str("fp"));
                A.Eq("welcome", c.Next().Str("t"));
            }
        }

        [Test]
        public static void WrongCodeIsRefusedAndRetryWorks()
        {
            using (var h = new FakeHost())
            using (var s = Start(h))
            using (var c = new Client(s.Port))
            {
                c.Send(new Dictionary<string, object> { ["t"] = "pair_hello", ["device_id"] = "thor-1", ["name"] = "Thor" });
                var ch = c.Next();
                A.Eq(5L, ch.Long("attempts_left"));
                A.False(ch.Bool("locked"));
                var wrong = h.Codes.Current == "000000" ? "111111" : "000000";
                c.Send(new Dictionary<string, object> { ["t"] = "pair_proof", ["proof"] = PairingCodes.Proof(wrong, ch.Str("nonce"), "thor-1") });
                var err = c.Next();
                A.Eq("pair_error", err.Str("t"));
                A.Eq("wrong_code", err.Str("error"));
                A.Eq(4L, err.Long("attempts_left"));
                // the nonce was used: another proof needs a new pair_hello
                c.Send(new Dictionary<string, object> { ["t"] = "pair_proof", ["proof"] = "00" });
                A.Eq("pair_hello_first", c.Next().Str("error"));
                A.Eq(0, h.Devices.All().Count);
                A.Eq(43, Pair(c, h, "thor-1", stream: false).Str("token").Length, "a second try with the right code pairs");
            }
        }

        [Test]
        public static void FiveWrongReplaceTwentyLock()
        {
            using (var h = new FakeHost())
            using (var s = Start(h))
            using (var c = new Client(s.Port))
            {
                string Try()
                {
                    c.Send(new Dictionary<string, object> { ["t"] = "pair_hello", ["device_id"] = "x", ["name"] = "x" });
                    var ch = c.Next();
                    c.Send(new Dictionary<string, object> { ["t"] = "pair_proof", ["proof"] = "00" });
                    return c.Next().Str("error");
                }
                for (int i = 0; i < 4; i++) A.Eq("wrong_code", Try());
                A.Eq("code_replaced", Try());
                for (int i = 0; i < 14; i++) Try();
                A.Eq("locked", Try());
                c.Send(new Dictionary<string, object> { ["t"] = "pair_hello", ["device_id"] = "x", ["name"] = "x" });
                A.True(c.Next().Bool("locked"), "the challenge says pairing is paused");
            }
        }

        [Test]
        public static void StreamPairFailureIsReported()
        {
            using (var h = new FakeHost { StreamPairResult = "the device's stream pairing didn't arrive in time" })
            using (var s = Start(h))
            using (var c = new Client(s.Port))
            {
                Pair(c, h, "thor-2");
                var st = c.Until("pair_stream").Last();
                A.False(st.Bool("ok"));
                A.True(st.Str("error").Contains("didn't arrive"));
                A.False(h.Devices.All().Single().StreamPaired, "the bridge token stays; only the stream half is missing");
            }
        }

        [Test]
        public static void TheThorsAddonSetAsksForAnUpdateCheck()
        {
            using (var h = new FakeHost())
            using (var s = Start(h))
            {
                var sets = new System.Collections.Concurrent.ConcurrentQueue<int>();
                int connects = 0;
                s.ThorAddonSet += n => sets.Enqueue(n);
                s.ThorConnected += () => System.Threading.Interlocked.Increment(ref connects);
                var token = h.Devices.Issue("thor-1", "Thor");
                using (var c = new Client(s.Port))
                {
                    var hello = Hello("thor-1", token);
                    hello["addon_set"] = 391;
                    c.Send(hello);
                    c.Until("backlog_end");
                    c.Send(new Dictionary<string, object> { ["t"] = "addons_status" });   // an older Thor: no set
                    c.Until("addons");
                    c.Send(new Dictionary<string, object> { ["t"] = "addons_status", ["addon_set"] = 392 });
                    c.Until("addons");
                }
                A.Eq(1, connects);
                A.Eq("391,392", string.Join(",", sets));
            }
        }

        [Test]
        public static void HelloWithTokenGetsBacklogThenLive()
        {
            using (var h = new FakeHost())
            using (var s = Start(h))
            {
                var token = h.Devices.Issue("thor-1", "Thor");
                for (int i = 1; i <= 3; i++) s.PublishDoc(new LogEvent { Kind = LogEventKind.Doc, Seq = i, Text = "{\"n\":" + i + "}" });
                using (var c = new Client(s.Port))
                {
                    c.Send(Hello("thor-1", token));
                    var msgs = c.Until("backlog_end");
                    A.Eq("welcome", msgs[0].Str("t"));
                    A.Eq(3L, msgs[0].Long("backlog"));
                    A.Eq("{\"n\":1}", msgs[1].Str("doc"));
                    A.Eq("{\"n\":3}", msgs[3].Str("doc"));
                    s.PublishLog("restart", "x", "_classic_beta_");
                    A.Eq("restart", c.Next().Str("event"));
                    s.PublishDoc(new LogEvent { Kind = LogEventKind.Doc, Seq = 1, Text = "{\"n\":\"new\"}" });
                    A.Eq("{\"n\":\"new\"}", c.Next().Str("doc"));
                    c.Send(new Dictionary<string, object> { ["t"] = "ping", ["id"] = "p1" });
                    A.Eq("p1", c.Until("pong").Last().Str("id"));
                    c.Send(new Dictionary<string, object> { ["t"] = "focus" });
                    A.False(c.Until("focus_result").Last().Bool("ok"));
                    c.Send(new Dictionary<string, object> { ["t"] = "something_new" });   // unknown types are ignored
                    c.Send(new Dictionary<string, object> { ["t"] = "addons_status" });
                    A.Eq("current", c.Until("addons").Last().Str("state"));
                }
                using (var c2 = new Client(s.Port))
                {
                    c2.Send(Hello("thor-1", token));
                    A.Eq(1L, c2.Until("welcome").Last().Long("backlog"), "a restart empties the backlog");
                }
            }
        }

        [Test]
        public static void BadOrRemovedTokenIsRefusedAndANewSessionReplacesTheOld()
        {
            using (var h = new FakeHost())
            using (var s = Start(h))
            {
                var token = h.Devices.Issue("thor-1", "Thor");
                using (var c = new Client(s.Port))
                {
                    c.Send(Hello("thor-1", "nope"));
                    A.Eq("unauthorized", c.Next().Str("error"));
                    A.Null(c.Next(), "then closed");
                    A.Eq(4401, c.Ws.CloseCode);
                }
                using (var first = new Client(s.Port))
                {
                    first.Send(Hello("thor-1", token));
                    first.Until("backlog_end");
                    using (var second = new Client(s.Port))
                    {
                        second.Send(Hello("thor-1", token));
                        second.Until("welcome");
                        while (first.Next() != null) { }
                        A.Eq(4409, first.Ws.CloseCode, "one session per device");
                    }
                }
                h.Devices.Remove("thor-1");
                using (var c = new Client(s.Port))
                {
                    c.Send(Hello("thor-1", token));
                    var e = c.Next();
                    A.Eq("unauthorized", e.Str("error"));
                    A.True(e.Str("detail").Contains("removed"));
                    A.Null(c.Next());
                    A.Eq(4401, c.Ws.CloseCode);
                }
            }
        }

        [Test]
        public static void NothingBeforeHello()
        {
            using (var h = new FakeHost())
            using (var s = Start(h))
            using (var c = new Client(s.Port))
            {
                s.PublishDoc(new LogEvent { Kind = LogEventKind.Doc, Seq = 1, Text = "{}" });
                c.Send(new Dictionary<string, object> { ["t"] = "focus" });
                A.Eq("hello_first", c.Next().Str("error"));
            }
        }

        [Test]
        public static void BrowserOriginsAreRefused()
        {
            using (var h = new FakeHost())
            using (var s = Start(h))
            {
                using (var evil = new Client(s.Port, origin: "https://evil.example")) A.True(evil.HandshakeStatus.Contains("403"), evil.HandshakeStatus);
                using (var evil = new Client(s.Port, tls: true, origin: "https://evil.example")) A.True(evil.HandshakeStatus.Contains("403"), "over TLS too");
                using (var ours = new Client(s.Port, origin: "http://localhost:" + s.Port)) A.True(ours.HandshakeStatus.Contains("101"), "our own test page");
            }
        }

        [Test]
        public static void TheThorsStreamModeReachesTheHost()
        {
            using (var h = new FakeHost())
            using (var s = Start(h))
            using (var c = new Client(s.Port))
            {
                Pair(c, h, "thor-8", stream: false);
                c.Until("backlog_end");
                c.Send(new Dictionary<string, object> { ["t"] = "stream_mode", ["w"] = 1920, ["h"] = 1080, ["fps"] = 120 });
                c.Send(new Dictionary<string, object> { ["t"] = "ping", ["id"] = "m" });
                c.Until("pong");
                A.Eq("1920,1080,120", h.Mode == null ? "none" : string.Join(",", h.Mode));
            }
        }

        /// <summary>the user's pick 2026-11-17 ("Yes, remember it"): the Thor's remembered game account reaches the host only with
        /// "remember"; "Ask each time" never hands one over (fake data only)</summary>
        [Test]
        public static void TheGameAccountComesOnlyWhenRemembered()
        {
            using (var h = new FakeHost())
            using (var s = Start(h))
            using (var c = new Client(s.Port))
            {
                Pair(c, h, "thor-10", stream: false);
                c.Until("backlog_end");
                void Login(Dictionary<string, object> extra, string want, string why)
                {
                    var n = h.LoginFiles;
                    var m = new Dictionary<string, object> { ["t"] = "login_file", ["email"] = "fake@example.invalid", ["password"] = "not-a-password" };
                    foreach (var kv in extra) m[kv.Key] = kv.Value;
                    c.Send(m);
                    for (int i = 0; i < 100 && h.LoginFiles == n; i++) Thread.Sleep(20);
                    A.Eq(n + 1, h.LoginFiles, why + ": handed over");
                    A.Eq(want, h.AccountList, why);
                }
                Login(new Dictionary<string, object> { ["game_account"] = "remember", ["account_list"] = "Fake1|!Fake2|" }, "Fake1|!Fake2|", "remembered");
                Login(new Dictionary<string, object> { ["game_account"] = "ask", ["account_list"] = "Fake1|!Fake2|" }, null, "ask each time");
                Login(new Dictionary<string, object> { ["game_account"] = "remember" }, null, "nothing remembered on the Thor");
                Login(new Dictionary<string, object>(), null, "an older Thor");
            }
        }

        [Test]
        public static void TheThorsHostCheckIsAnswered()
        {
            using (var h = new FakeHost())
            using (var s = Start(h))
            using (var c = new Client(s.Port))
            {
                Pair(c, h, "thor-8b", stream: false);
                c.Until("backlog_end");
                c.Send(new Dictionary<string, object> { ["t"] = "host_check" });
                var r = c.Until("host_check_result").Last();
                A.Eq(1, h.HostChecks);
                A.Eq("restarting", r.Str("state"));
                A.True(Json.Write(r).Contains("53989"), Json.Write(r));
            }
        }

        [Test]
        public static void TheThorsPcTestIsAnswered()
        {
            using (var h = new FakeHost())
            using (var s = Start(h))
            using (var c = new Client(s.Port))
            {
                Pair(c, h, "thor-8c", stream: false);
                c.Until("backlog_end");
                c.Send(new Dictionary<string, object> { ["t"] = "pc_test" });
                var r = c.Until("pc_test_result").Last();
                A.Eq(1, h.PcTests);
                A.Eq("own", r.Str("screen"));
                A.True(Json.Write(r).Contains("All 6 ready"), Json.Write(r));
            }
        }

        [Test]
        public static void UnpairRemovesTheDevice()
        {
            using (var h = new FakeHost())
            using (var s = Start(h))
            using (var c = new Client(s.Port))
            {
                var token = Pair(c, h, "thor-9", stream: false).Str("token");
                c.Until("backlog_end");
                c.Send(new Dictionary<string, object> { ["t"] = "unpair" });
                c.Until("unpaired");
                A.False(h.Devices.Validate("thor-9", token));
            }
        }

        [Test]
        public static void TheThorsRetryStartsTheScreenTriesOver()
        {
            using (var h = new FakeHost())
            using (var s = Start(h))
            using (var c = new Client(s.Port))
            {
                Pair(c, h, "thor-8d", stream: false);
                c.Until("backlog_end");
                c.Send(new Dictionary<string, object> { ["t"] = "screen_retry" });
                c.Send(new Dictionary<string, object> { ["t"] = "pc_test" });
                c.Until("pc_test_result");
                A.Eq(1, h.ScreenRetries);
            }
        }

        /// <summary>the user's ruling 2026-11-18 ("Stop and show it"): the Thor's Retry after Desktop stopped reaches the host, once
        /// per press</summary>
        [Test]
        public static void TheThorsWowRetryReachesTheHost()
        {
            using (var h = new FakeHost())
            using (var s = Start(h))
            using (var c = new Client(s.Port))
            {
                Pair(c, h, "thor-8e", stream: false);
                c.Until("backlog_end");
                c.Send(new Dictionary<string, object> { ["t"] = "wow_retry" });
                c.Send(new Dictionary<string, object> { ["t"] = "pc_test" });
                c.Until("pc_test_result");
                var until = DateTime.UtcNow.AddSeconds(3);
                while (h.WowRetries == 0 && DateTime.UtcNow < until) System.Threading.Thread.Sleep(20);
                A.Eq(1, h.WowRetries);
            }
        }

        /// <summary>0.2.35: a Thor that shows Desktop's stop says "wow_stop" in its hello; an older one (1487) says nothing, so its
        /// reconnect can count as its Retry (AppController.OnThorHello)</summary>
        [Test]
        public static void TheHelloSaysWhetherTheThorShowsTheStop()
        {
            using (var h = new FakeHost())
            using (var s = Start(h))
            {
                var seen = new System.Collections.Concurrent.ConcurrentQueue<bool>();
                s.ThorHello += x => seen.Enqueue(x.KnowsStop);
                var token = h.Devices.Issue("thor-1", "Thor");
                using (var c = new Client(s.Port))
                {
                    c.Send(Hello("thor-1", token));      // Thor 1487
                    c.Until("backlog_end");
                }
                using (var c = new Client(s.Port))
                {
                    var hello = Hello("thor-1", token);
                    hello["wow_stop"] = true;
                    c.Send(hello);
                    c.Until("backlog_end");
                    A.True(s.Sessions().Any(x => x.KnowsStop), "the live session knows it");
                }
                var until = DateTime.UtcNow.AddSeconds(3);
                while (seen.Count < 2 && DateTime.UtcNow < until) Thread.Sleep(20);
                A.Eq("False,True", string.Join(",", seen.OrderBy(x => x)));
            }
        }

        /// <summary>the user's ruling 2026-11-18: the hello carries the Thor's own UI scale ("ui_scale"); none = the PC is left alone</summary>
        [Test]
        public static void TheHelloCarriesTheThorsUiScale()
        {
            using (var h = new FakeHost())
            using (var s = Start(h))
            {
                var seen = new System.Collections.Concurrent.ConcurrentQueue<string>();
                s.ThorHello += x => seen.Enqueue(x.UiScale == null ? "none" : x.UiScale["useUiScale"] + "/" + x.UiScale["uiScale"]);
                var token = h.Devices.Issue("thor-1", "Thor");
                using (var c = new Client(s.Port))
                {
                    c.Send(Hello("thor-1", token));      // an older Thor, or one with no UI scale lines
                    c.Until("backlog_end");
                }
                using (var c = new Client(s.Port))
                {
                    var hello = Hello("thor-1", token);
                    hello["ui_scale"] = new Dictionary<string, object> { ["useUiScale"] = "1", ["uiScale"] = "0.64" };
                    c.Send(hello);
                    c.Until("backlog_end");
                }
                var until = DateTime.UtcNow.AddSeconds(3);
                while (seen.Count < 2 && DateTime.UtcNow < until) Thread.Sleep(20);
                A.Eq("1/0.64,none", string.Join(",", seen.OrderBy(x => x)));
            }
        }
    }
}
