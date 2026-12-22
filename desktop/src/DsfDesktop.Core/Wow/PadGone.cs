using System;
using System.Collections.Generic;
using System.Linq;

namespace DsfDesktop.Wow
{
    /// <summary>
    /// THE PC AFTER A STREAM. A player ended the stream and played on at the PC: the add-ons still believed the handheld was there, so
    /// vendor, mail and room windows stayed invisible until a /reload. The handheld tells Desktop beforehand where the add-ons' pad takes
    /// the word ("pad_spot": the cells of 38, 37, 16 and 17 on row "pnav"; Safety.lua dr2), and Desktop - which sees the connection go
    /// however it goes - clicks it there:
    ///  - HERE (38, 37, 16) every <see cref="HereEveryS"/> s while the handheld streams: the add-ons' lease, so they give the game back by
    ///    themselves should Desktop die (20 minutes without it);
    ///  - GONE (38, 37, 17) once there has been no handheld, or no picture on it, for <see cref="GoneS"/> s; again until the add-ons have
    ///    answered in their log, at most <see cref="MaxTries"/> times. A handheld back within the time changes nothing, one back later wakes
    ///    the add-ons itself with its restore tap.
    /// Pure: AppController asks <see cref="Step"/> once a second and posts the clicks (PadClicker, quiet as every pad press).
    /// </summary>
    public sealed class PadGone
    {
        /// <summary>longer than the handheld's own reconnects (1, 2, 4, 8, 15 s) and a stream restarted for a setting</summary>
        public const double GoneS = 30;
        /// <summary>longer than the 5 minutes after which the game calls a player away: the click is input to it, and a player who has
        /// left must still go away (then <see cref="Away"/> stops it); two fit in the add-ons' 20 minutes, so one may be lost</summary>
        public const double HereEveryS = 420;
        /// <summary>a due HERE waits this long at most for a moment without the player's own presses</summary>
        public const double HereWaitS = 60, QuietS = 5;
        public const int MaxTries = 8;
        public const double RetryS = 15, SlowRetryS = 60;
        public const int GapMs = 120;

        public enum Act { None, Here, Gone }

        public sealed class Spot
        {
            public long Boot;
            public bool Up;
            public double Pw, Ph, Y, Mark, Mark2, Here, Gone;
            /// <summary>WoW's window and its client size when the handheld said it</summary>
            public IntPtr Hwnd;
            public int Cw, Ch;
        }

        readonly object gate = new object();
        Spot spot;
        /// <summary>the handhelds that said their picture is up (two may be paired): one without a picture never speaks for the other</summary>
        readonly HashSet<string> ups = new HashSet<string>();
        bool armed, away;
        DateTime? goneAt;
        DateTime lastHere = DateTime.MinValue, lastTry = DateTime.MinValue;
        int tries;

        /// <summary>the handheld's "pad_spot" (null = not usable)</summary>
        public static Spot Parse(Dictionary<string, object> m)
        {
            var s = new Spot
            {
                Pw = PadClick.Num(m, "pw"), Ph = PadClick.Num(m, "ph"), Y = PadClick.Num(m, "y"),
                Mark = PadClick.Num(m, "mark"), Mark2 = PadClick.Num(m, "mark2"), Here = PadClick.Num(m, "here"), Gone = PadClick.Num(m, "gone"),
                Up = m != null && m.TryGetValue("up", out var u) && u is bool b && b
            };
            var boot = PadClick.Num(m, "boot");
            s.Boot = double.IsNaN(boot) ? 0 : (long)boot;
            if (!(s.Pw >= 100) || !(s.Ph >= 100) || s.Pw > 16384 || s.Ph > 16384) return null;
            foreach (var x in new[] { s.Mark, s.Mark2, s.Here, s.Gone }) if (!(x >= 0) || !(x < s.Pw)) return null;
            return s.Y >= 0 && s.Y < s.Ph ? s : null;
        }

        /// <summary>[device] says its spot; [cw] x [ch] = the client size of WoW's window [hwnd] now</summary>
        public void Set(Spot s, IntPtr hwnd, int cw, int ch, string device)
        {
            if (s == null) return;
            lock (gate)
            {
                if (s.Up) ups.Add(device ?? ""); else ups.Remove(device ?? "");
                s.Hwnd = hwnd; s.Cw = cw; s.Ch = ch;
                // a new load of the add-ons, or the picture up on the handheld that says it: a goodbye is owed again
                if (spot == null || spot.Boot != s.Boot || s.Up) { armed = true; away = false; tries = 0; goneAt = null; }
                spot = s;
            }
        }

        /// <summary>the add-ons answered the goodbye (their log)</summary>
        public void Answered() { lock (gate) if (tries > 0) armed = false; }
        /// <summary>the add-ons say the player is away (AFK) / back: no HERE meanwhile (their lease waits too)</summary>
        public void Away(bool on) { lock (gate) away = on; }
        /// <summary>the character logged out or the interface reloads: idle by itself; the handheld says the next load's spot</summary>
        public void LoggedOut() { lock (gate) { spot = null; armed = false; } }

        /// <summary>once a second. [connected] = the devices of the open connections; [quiet] = none of its presses for <see cref="QuietS"/> s</summary>
        public Act Step(DateTime now, IEnumerable<string> connected, bool quiet)
        {
            lock (gate)
            {
                if (spot == null || !armed) return Act.None;
                if (connected.Any(ups.Contains))
                {
                    goneAt = null; tries = 0;
                    if (away) return Act.None;
                    var since = (now - lastHere).TotalSeconds;
                    if (since < HereEveryS || (!quiet && since < HereEveryS + HereWaitS)) return Act.None;
                    lastHere = now;
                    return Act.Here;
                }
                if (!goneAt.HasValue) goneAt = now;
                if ((now - goneAt.Value).TotalSeconds < GoneS) return Act.None;
                if (tries > 0 && (now - lastTry).TotalSeconds < (tries < 5 ? RetryS : SlowRetryS)) return Act.None;
                if (tries >= MaxTries) { armed = false; return Act.None; }
                tries++; lastTry = now; away = false;
                lastHere = DateTime.MinValue;       // the handheld back: the lease at once
                return Act.Gone;
            }
        }

        /// <summary>Desktop closes: the goodbye now if one is owed</summary>
        public Act Leave() { lock (gate) { if (spot == null || !armed) return Act.None; armed = false; return Act.Gone; } }

        /// <summary>the clicks for [act] in WoW's client pixels as it stands now; null + [why] = not to be clicked</summary>
        public List<PadClick.Tap> Taps(Act act, IntPtr hwnd, int cw, int ch, out string why)
        {
            why = null;
            Spot s;
            lock (gate) s = spot;
            if (s == null || act == Act.None) { why = "no_spot"; return null; }
            if (hwnd == IntPtr.Zero) { why = "no_wow"; return null; }
            if (hwnd != s.Hwnd) { why = "another_wow"; return null; }
            if (cw <= 0 || ch <= 0) { why = "no_client"; return null; }
            var l = new List<PadClick.Tap>();
            foreach (var gx in new[] { s.Mark, s.Mark2, act == Act.Here ? s.Here : s.Gone })
            {
                int x, y;
                if (cw == s.Cw && ch == s.Ch)
                {
                    if (!PadClick.ToClient(gx, s.Y, s.Pw, s.Ph, cw, ch, out x, out y)) { why = "outside"; return null; }
                }
                // the monitor's own mode came back after the stream and WoW's window with it: the add-on lays its pad out again, in whole
                // pixels centred on the top edge (TapPad.lua's layout), so the cell keeps its place from the middle and from the top. Only
                // where the pad's pixels were the client's own
                else if (Math.Abs(s.Cw - s.Pw) < 1 && Math.Abs(s.Ch - s.Ph) < 1)
                {
                    x = (int)Math.Floor(gx) + (cw >> 1) - (s.Cw >> 1);
                    y = (int)Math.Floor(s.Y);
                    if (x < 0 || x >= cw || y >= ch) { why = "outside"; return null; }
                }
                else { why = "moved"; return null; }
                l.Add(new PadClick.Tap { X = x + 0.5, Y = y + 0.5, WaitMs = l.Count == 0 ? 0 : GapMs });
            }
            return l;
        }

        /// <summary>what a document of the add-ons says here: 1 = the goodbye answered, 2 = logged out / reloading, 3 / 4 = the player
        /// is away / back, 0 = nothing</summary>
        public static int Word(string json)
        {
            if (json == null || json.Length > 6000 || json.IndexOf("\"type\":\"", StringComparison.Ordinal) < 0) return 0;
            if (json.IndexOf("\"type\":\"bye\"", StringComparison.Ordinal) >= 0) return 2;
            if (json.IndexOf("\"type\":\"drive\"", StringComparison.Ordinal) < 0) return 0;
            if (json.IndexOf("\"bye\":", StringComparison.Ordinal) >= 0) return 1;
            return json.IndexOf("\"away\":1", StringComparison.Ordinal) >= 0 ? 3 : json.IndexOf("\"away\":0", StringComparison.Ordinal) >= 0 ? 4 : 0;
        }
    }
}
