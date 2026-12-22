using System;
using System.Collections.Generic;
using System.Linq;
using DsfDesktop.Wow;

namespace DsfDesktop.App
{
    /// <summary>
    /// 0.2.42, the user's picks 2026-11-18: DESKTOP CLICKS THE PAD while streaming (PadClick: the exact pixel in the _forever_ client,
    /// no cursor on the stream when WoW takes posted clicks) and POLESTAR PROGRESS FOLLOWS between Local and Streaming
    /// (PolestarSvSync: the account's and each character's Polestar.lua, the Thor merging). Both only reach here from a pinned wss
    /// session (BridgeServer).
    /// </summary>
    public sealed partial class AppController
    {
        PadClicker padClicker;
        readonly object padGate = new object();

        IPadClickOs padOs;

        PadClicker Clicker()
        {
            lock (padGate)
            {
                if (padClicker != null) return padClicker;
                padOs = new Win32PadClickOs(() => FlavorDirOrNull, () => Stream == StreamState.Streaming);
                return padClicker = new PadClicker(padOs);
            }
        }

        public void PadClick(Dictionary<string, object> m, Action<Dictionary<string, object>> done) => Clicker().Enqueue(m, done);

        // ---------------------------------------------------------------- the add-ons told that the handheld is here / has gone (PadGone)

        readonly PadGone padGone = new PadGone();

        /// <summary>the Thor's "pad_spot": where the add-ons take the word</summary>
        public void PadSpot(Dictionary<string, object> m, string deviceId)
        {
            var s = PadGone.Parse(m);
            if (s == null) { Log.I("pad word: the Thor's spot is not usable"); return; }
            Clicker();
            var h = padOs.WowWindow();
            var c = h == IntPtr.Zero ? null : padOs.Client(h);
            padGone.Set(s, h, c?.W ?? 0, c?.H ?? 0, deviceId);
        }

        /// <summary>once a second (the slow tick)</summary>
        void PadGoneTick()
        {
            bool quiet = padClicker == null || (DateTime.UtcNow - padClicker.LastThorAt).TotalSeconds >= PadGone.QuietS;
            var act = padGone.Step(DateTime.UtcNow, Bridge == null ? new string[0] : Bridge.Sessions().Select(x => x.DeviceId), quiet);
            if (act == PadGone.Act.None) return;
            var taps = PadGoneTaps(act, out var cw, out var ch);
            if (taps != null) Clicker().Say(taps, cw, ch);
        }

        List<PadClick.Tap> PadGoneTaps(PadGone.Act act, out int cw, out int ch)
        {
            Clicker();
            var h = padOs.WowWindow();
            var c = h == IntPtr.Zero ? null : padOs.Client(h);
            cw = c?.W ?? 0; ch = c?.H ?? 0;
            var taps = padGone.Taps(act, h, cw, ch, out var why);
            if (act == PadGone.Act.Gone) Log.I("pad word: the handheld has gone" + (taps == null ? ", not said (" + why + ")" : ""));
            if (why == "no_wow" || why == "another_wow") padGone.LoggedOut();       // that game is over: the next one starts idle
            return taps;
        }

        /// <summary>Desktop closes: the add-ons told now (nothing can click for the handheld any more)</summary>
        void PadGoneAtExit()
        {
            if (padGone.Leave() == PadGone.Act.None) return;
            var taps = PadGoneTaps(PadGone.Act.Gone, out var cw, out var ch);
            if (taps != null) Clicker().Run(new PadBatch { Pw = cw, Ph = ch, Taps = taps, At = DateTime.UtcNow, Own = true });
        }

        void PadGoneHeard(string doc)
        {
            var w = PadGone.Word(doc);
            if (w == 1) padGone.Answered(); else if (w == 2) padGone.LoggedOut(); else if (w >= 3) padGone.Away(w == 3);
        }

        public Dictionary<string, object> PsRead(string acctHash)
        {
            lock (svGate)
            {
                if (WowRunsNow()) { Log.I("polestar sync: WoW is running; not read"); return new Dictionary<string, object> { ["state"] = "running" }; }
                var acct = SvAccountDir(acctHash, out var why);
                if (acct == null) { Log.I("polestar sync: nothing read (" + why + ")"); return new Dictionary<string, object> { ["state"] = "none", ["why"] = why }; }
                var files = PolestarSvSync.Read(acct);
                Log.I("polestar sync: read " + files.Count(f => f["exists"] is bool b && b) + " of " + files.Count + " Polestar files for the Thor");
                return new Dictionary<string, object> { ["state"] = "ok", ["acct"] = acctHash ?? "", ["files"] = files };
            }
        }

        public Dictionary<string, object> PsWrite(string acctHash, List<Dictionary<string, object>> docs)
        {
            lock (svGate)
            {
                var results = new List<Dictionary<string, object>>();
                var running = WowRunsNow();
                var acct = running ? null : SvAccountDir(acctHash, out _);
                var counts = new Dictionary<string, int>();
                foreach (var d in docs ?? new List<Dictionary<string, object>>())
                {
                    var key = d.Str("key");
                    var state = running ? "running" : acct == null ? "none"
                        : PolestarSvSync.Write(acct, key, d.Str("var"), d.Str("lua"), d.Long("n"), d.Str("if_hash"), DateTime.UtcNow);
                    counts[state] = counts.TryGetValue(state, out var n) ? n + 1 : 1;
                    results.Add(new Dictionary<string, object> { ["key"] = key ?? "?", ["state"] = state });
                }
                // one terse line: the outcomes counted (a character's key is never logged)
                Log.I("polestar sync: " + string.Join(", ", counts.Select(kv => kv.Value + " " + kv.Key)));
                return new Dictionary<string, object> { ["results"] = results };
            }
        }
    }
}
