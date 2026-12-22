using System;
using System.Collections.Generic;
using System.Linq;
using System.Threading;
using DsfDesktop.Wow;

namespace DsfDesktop.Tests
{
    /// <summary>The PC after a stream (PadGone): when Desktop tells the add-ons that the handheld is here or has gone, and where it clicks.
    /// Pure and recorders only: no input reaches this PC.</summary>
    public static class PadGoneTests
    {
        static readonly DateTime T0 = new DateTime(2026, 12, 22, 20, 0, 0, DateTimeKind.Utc);
        static readonly IntPtr Wow = (IntPtr)0x77;

        static Dictionary<string, object> Msg(bool up = true, long boot = 5) => new Dictionary<string, object>
        {
            ["t"] = "pad_spot", ["boot"] = boot, ["up"] = up, ["pw"] = 1920.0, ["ph"] = 1080.0, ["y"] = 55.5,
            ["mark"] = 1071.5, ["mark2"] = 1065.5, ["here"] = 939.5, ["gone"] = 945.5
        };

        static PadGone Ready(bool up = true)
        {
            var g = new PadGone();
            g.Set(PadGone.Parse(Msg(up)), Wow, 1920, 1080, "thor");
            return g;
        }

        /// <summary>every second of [secs]: what was said, "s:act"</summary>
        static List<string> Run(PadGone g, ref DateTime t, int secs, bool here, bool quiet = true)
        {
            var said = new List<string>();
            for (int i = 0; i < secs; i++)
            {
                var a = g.Step(t, here ? new[] { "thor" } : new string[0], quiet);
                if (a != PadGone.Act.None) said.Add(i + ":" + a);
                t = t.AddSeconds(1);
            }
            return said;
        }

        [Test]
        public static void AnHourOfQuietPlayIsOnlyEverHere()
        {
            var g = Ready(); var t = T0;
            var said = Run(g, ref t, 3600, here: true);
            A.Eq(9, said.Count, "every 7 minutes");
            A.True(said.All(s => s.EndsWith(":Here")));
            // a player who never stops pressing: a minute later at most
            g = Ready(); t = T0;
            Run(g, ref t, 1, here: true);
            A.Eq("479:Here", string.Join(",", Run(g, ref t, 600, here: true, quiet: false)));
        }

        [Test]
        public static void APlayerWhoIsAwayIsLeftAwayAndStillGetsTheGoodbye()
        {
            A.True(PadGone.HereEveryS > 330, "the game's 5 minutes and the add-ons' half-minute look fit between two clicks");
            A.Eq(3, PadGone.Word("{\"away\":1,\"n\":2,\"on\":true,\"type\":\"drive\"}"));
            A.Eq(4, PadGone.Word("{\"away\":0,\"n\":2,\"on\":true,\"type\":\"drive\"}"));
            var g = Ready(); var t = T0;
            Run(g, ref t, 10, here: true);
            g.Away(true);
            A.Eq(0, Run(g, ref t, 3600, here: true).Count, "no click keeps them from the game's own log out");
            g.Away(false);
            A.Eq("0:Here", string.Join(",", Run(g, ref t, 100, here: true)));
            g.Away(true);
            A.Eq("30:Gone", string.Join(",", Run(g, ref t, 40, here: false)));
        }

        [Test]
        public static void ABrokenConnectionIsAGoodbyeAfterHalfAMinuteAndAgainUntilAnswered()
        {
            var g = Ready(); var t = T0;
            Run(g, ref t, 10, here: true);
            A.Eq("30:Gone,45:Gone", string.Join(",", Run(g, ref t, 50, here: false)));
            g.Answered();
            A.Eq(0, Run(g, ref t, 3600, here: false).Count, "answered: nothing more");
            // never answered (an older add-on, WoW minimised): 8 times at most
            g = Ready(); t = T0;
            A.Eq(PadGone.MaxTries, Run(g, ref t, 7200, here: false).Count);
        }

        [Test]
        public static void ABlipIsNoGoodbyeAndAReturnIsHereAgain()
        {
            var g = Ready(); var t = T0;
            Run(g, ref t, 10, here: true);
            A.Eq(0, Run(g, ref t, 29, here: false).Count, "the handheld's own reconnect takes less");
            A.Eq(0, Run(g, ref t, 60, here: true).Count);
            Run(g, ref t, 40, here: false);
            g.Answered();
            // a new connection says the spot again with its picture up
            g.Set(PadGone.Parse(Msg()), Wow, 1920, 1080, "thor");
            A.Eq("0:Here", string.Join(",", Run(g, ref t, 100, here: true)));
            A.Eq("30:Gone", string.Join(",", Run(g, ref t, 40, here: false)), "and its next goodbye");
        }

        [Test]
        public static void ConnectedWithNoPictureIsGoneToo()
        {
            var g = Ready(); var t = T0;
            Run(g, ref t, 10, here: true);
            g.Set(PadGone.Parse(Msg(up: false)), Wow, 1920, 1080, "thor");      // Home pressed on the handheld: the bridge stays, the stream went
            A.Eq("30:Gone", string.Join(",", Run(g, ref t, 40, here: true)));
            g.Answered();
            g.Set(PadGone.Parse(Msg(up: false)), Wow, 1920, 1080, "thor");
            A.Eq(0, Run(g, ref t, 600, here: true).Count, "said again without a picture: not owed again");
            g.Set(PadGone.Parse(Msg()), Wow, 1920, 1080, "thor");
            A.Eq("0:Here", string.Join(",", Run(g, ref t, 30, here: true)));
        }

        [Test]
        public static void ASecondHandheldWithoutAPictureSpeaksForItselfOnly()
        {
            var g = Ready(); var t = T0;
            var both = new[] { "thor", "duo" };
            g.Set(PadGone.Parse(Msg(up: false)), Wow, 1920, 1080, "duo");
            var said = new List<string>();
            for (int i = 0; i < 300; i++, t = t.AddSeconds(1)) { var a = g.Step(t, both, true); if (a != PadGone.Act.None) said.Add(i + ":" + a); }
            A.Eq("0:Here", string.Join(",", said), "the first one plays on");
            said.Clear();                                               // its battery dies; the second stays connected, still no picture
            for (int i = 0; i < 40; i++, t = t.AddSeconds(1)) { var a = g.Step(t, new[] { "duo" }, true); if (a != PadGone.Act.None) said.Add(i + ":" + a); }
            A.Eq("30:Gone", string.Join(",", said));
        }

        [Test]
        public static void ALogoutEndsItUntilTheNextLoadsSpot()
        {
            var g = Ready(); var t = T0;
            g.LoggedOut();
            A.Eq(0, Run(g, ref t, 600, here: false).Count);
            g.Set(PadGone.Parse(Msg(boot: 6)), Wow, 1920, 1080, "thor");
            A.Eq("30:Gone", string.Join(",", Run(g, ref t, 40, here: false)));
            A.Eq(PadGone.Act.Gone, g.Leave(), "Desktop closing says it at once");
            A.Eq(PadGone.Act.None, g.Leave());
            A.Eq(PadGone.Act.None, new PadGone().Leave());
        }

        static string At(List<PadClick.Tap> l) => l == null ? "none" : string.Join(" ", l.Select(p => p.X + "," + p.Y + "+" + p.WaitMs));

        [Test]
        public static void TheClicksFollowTheWindowOrAreNotMade()
        {
            var g = Ready();
            A.Eq("1071.5,55.5+0 1065.5,55.5+120 945.5,55.5+120", At(g.Taps(PadGone.Act.Gone, Wow, 1920, 1080, out var why)));
            A.Eq("1071.5,55.5+0 1065.5,55.5+120 939.5,55.5+120", At(g.Taps(PadGone.Act.Here, Wow, 1920, 1080, out why)));
            // the monitor back to its own mode: the add-on's pad is centred again, the rows keep their pixels from the top
            A.Eq("1391.5,55.5+0 1385.5,55.5+120 1265.5,55.5+120", At(g.Taps(PadGone.Act.Gone, Wow, 2560, 1440, out why)));
            A.Null(g.Taps(PadGone.Act.Gone, (IntPtr)0x88, 1920, 1080, out why)); A.Eq("another_wow", why);
            A.Null(g.Taps(PadGone.Act.Gone, IntPtr.Zero, 0, 0, out why)); A.Eq("no_wow", why);
            A.Null(g.Taps(PadGone.Act.Gone, Wow, 0, 0, out why)); A.Eq("no_client", why);
            A.Null(new PadGone().Taps(PadGone.Act.Gone, Wow, 1920, 1080, out why)); A.Eq("no_spot", why);
            // a pad whose pixels were not the client's own: only at the size it was said for
            var s = new PadGone();
            s.Set(PadGone.Parse(Msg()), Wow, 1280, 720, "thor");
            A.NotNull(s.Taps(PadGone.Act.Gone, Wow, 1280, 720, out why));
            A.Null(s.Taps(PadGone.Act.Gone, Wow, 1600, 900, out why)); A.Eq("moved", why);
        }

        [Test]
        public static void ABadSpotIsNone()
        {
            A.Null(PadGone.Parse(null));
            A.Null(PadGone.Parse(new Dictionary<string, object>()));
            foreach (var k in new[] { "pw", "y", "mark", "mark2", "here", "gone" }) { var m = Msg(); m[k] = -1.0; A.Null(PadGone.Parse(m), k); }
            var far = Msg(); far["gone"] = 1920.0; A.Null(PadGone.Parse(far));
        }

        [Test]
        public static void TheAddOnsAnswerIsReadFromTheirLog()
        {
            A.Eq(1, PadGone.Word("{\"bye\":1,\"n\":2,\"on\":false,\"type\":\"drive\",\"v\":\"dr2\",\"via\":\"desktop\"}"));
            A.Eq(0, PadGone.Word("{\"n\":2,\"on\":true,\"type\":\"drive\",\"v\":\"dr2\"}"), "a hello");
            A.Eq(2, PadGone.Word("{\"boot\":5,\"type\":\"bye\",\"v\":\"hub102\",\"why\":\"logout\"}"));
            A.Eq(0, PadGone.Word("{\"text\":\"\\\"type\\\":\\\"bye\\\"\",\"type\":\"chat\"}"), "a player's words are escaped");
            A.Eq(0, PadGone.Word(null)); A.Eq(0, PadGone.Word(""));
        }

        sealed class Rec : IPadClickOs
        {
            public readonly List<string> Calls = new List<string>();
            public DateTime T = T0;
            public IntPtr WowWindow() => Wow;
            public Displays.RECT? Client(IntPtr h) => new Displays.RECT { Left = 0, Top = 0, Right = 1920, Bottom = 1080 };
            public bool Streaming() => false;                                   // the stream is over
            public bool Post(IntPtr h, int msg, IntPtr w, IntPtr l) { if (msg == PadClick.WM_LBUTTONDOWN) Calls.Add((l.ToInt32() & 0xFFFF) + "," + (l.ToInt32() >> 16)); return true; }
            public void Sleep(int ms) { T = T.AddMilliseconds(ms); }
            public DateTime Now() => T;
        }

        [Test]
        public static void DesktopsOwnWordIsClickedWithoutAStreamAndThePlayersPressesAreNot()
        {
            var os = new Rec();
            var g = Ready();
            using (var c = new PadClicker(os) { Log = null })
            {
                c.Say(g.Taps(PadGone.Act.Gone, Wow, 1920, 1080, out _), 1920, 1080);
                var until = DateTime.UtcNow.AddSeconds(5);
                while (os.Calls.Count < 3 && DateTime.UtcNow < until) Thread.Sleep(10);
            }
            A.Eq("1071,55|1065,55|945,55", string.Join("|", os.Calls));
            var theirs = new PadBatch { Pw = 1920, Ph = 1080, At = os.T, Taps = new List<PadClick.Tap> { new PadClick.Tap { X = 10.5, Y = 15.5 } } };
            A.Eq("not_streaming", new PadClicker(os) { Log = null }.Run(theirs).Str("why"));
        }

        [Test]
        public static void OnlyAPinnedSessionsSpotCounts()
        {
            using (var h = new FakeHost())
            using (var s = BridgeTests.Start(h))
            {
                var hello = new Dictionary<string, object> { ["t"] = "hello", ["proto"] = 1, ["device_id"] = "thor-1", ["token"] = h.Devices.Issue("thor-1", "Thor") };
                foreach (var tls in new[] { false, true })
                    using (var c = new Client(s.Port, tls: tls))
                    {
                        c.Send(hello);
                        var w = c.Until("backlog_end").First(m => m.Str("t") == "welcome");
                        A.True(((object[])w["caps"]).Contains("pad_spot"));
                        c.Send(Msg());
                        c.Send(new Dictionary<string, object> { ["t"] = "ping", ["id"] = "1" });
                        c.Until("pong");
                        A.Eq(tls ? 1 : 0, h.PadSpots);
                    }
            }
        }
    }
}
