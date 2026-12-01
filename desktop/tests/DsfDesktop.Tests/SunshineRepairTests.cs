using System;
using System.Collections.Generic;
using System.Linq;
using System.Net;
using System.Net.Http;
using System.Text;
using System.Threading;
using System.Threading.Tasks;
using DsfDesktop.App;
using DsfDesktop.Sunshine;

namespace DsfDesktop.Tests
{
    /// <summary>
    /// Players 2026-11-29 (1.0.43): pairing a Thor again with a PC it was paired with before ended in Sunshine's https /pair 401
    /// "Certificate verification failed" ("refused the Thor's certificate"): the PC's Sunshine still held this Thor's old entry under the
    /// same name. Desktop now unpairs this device's old Sunshine entries before it hands Sunshine the PIN, and any left after a success.
    /// </summary>
    public static class SunshineRepairTests
    {
        const string Thor = "AYN Thor (abcd1234)";

        /// <summary>a fake Sunshine web API: clients (name, uuid), one Moonlight client waiting with its pairing, every call in order</summary>
        sealed class FakeSunshine : HttpMessageHandler
        {
            public readonly List<KeyValuePair<string, string>> Clients = new List<KeyValuePair<string, string>>();
            public readonly List<string> Calls = new List<string>();
            public bool ListFails;
            /// <summary>uuids whose first unpair Sunshine answers with status false (and keeps the entry)</summary>
            public readonly HashSet<string> StickyOnce = new HashSet<string>();
            public bool Waiting = true;
            public string NewUuid = "new-0001";

            static HttpResponseMessage Ok(string json) =>
                new HttpResponseMessage(HttpStatusCode.OK) { Content = new StringContent(json, Encoding.UTF8, "application/json") };

            protected override Task<HttpResponseMessage> SendAsync(HttpRequestMessage req, CancellationToken ct)
            {
                var path = req.RequestUri.AbsolutePath;
                var body = req.Content == null ? "" : req.Content.ReadAsStringAsync().Result;
                lock (this)
                {
                    Calls.Add(req.Method.Method + " " + path + (body.Length > 0 ? " " + body : ""));
                    if (path == "/api/csrf-token") return Task.FromResult(Ok("{\"csrf_token\":\"t\"}"));
                    if (path == "/api/clients/list")
                    {
                        if (ListFails) return Task.FromResult(new HttpResponseMessage(HttpStatusCode.InternalServerError) { Content = new StringContent("boom") });
                        return Task.FromResult(Ok("{\"named_certs\":[" + string.Join(",", Clients.Select(c => "{\"name\":\"" + c.Key + "\",\"uuid\":\"" + c.Value + "\"}")) + "],\"status\":true}"));
                    }
                    if (path == "/api/clients/unpair")
                    {
                        var uuid = Json.ReadObject(body).Str("uuid");
                        if (StickyOnce.Remove(uuid)) return Task.FromResult(Ok("{\"status\":false}"));
                        var n = Clients.RemoveAll(c => c.Value == uuid);
                        return Task.FromResult(Ok("{\"status\":" + (n > 0 ? "true" : "false") + "}"));
                    }
                    if (path == "/api/pin" && req.Method == HttpMethod.Get)
                        return Task.FromResult(Ok(Waiting ? "{\"pairings\":[{\"id\":\"0123456789abcdef0123456789abcdef\",\"name\":\"\"}]}" : "{\"pairings\":[]}"));
                    if (path == "/api/pin")
                    {
                        // the Thor's handshake goes through: Sunshine keeps it as a new client under the name we gave
                        var o = Json.ReadObject(body);
                        Waiting = false;
                        Clients.Add(new KeyValuePair<string, string>(o.Str("name"), NewUuid));
                        return Task.FromResult(Ok("{\"status\":true}"));
                    }
                    return Task.FromResult(new HttpResponseMessage(HttpStatusCode.NotFound) { Content = new StringContent("{}") });
                }
            }

            public int IndexOf(string start) => Calls.FindIndex(c => c.StartsWith(start, StringComparison.Ordinal));
            public List<string> Named(string name) { lock (this) return Clients.Where(c => c.Key == name).Select(c => c.Value).ToList(); }
        }

        static string Pair(FakeSunshine fake, Func<string, bool> sameDevice = null)
        {
            using (var api = new SunshineApi(fake, "https://127.0.0.1:1"))
                return api.CompletePairing("1234", Thor, "192.168.1.50", TimeSpan.FromSeconds(10), CancellationToken.None, sameDevice).Result;
        }

        [Test]
        public static void StaleEntryOfThisThorIsUnpairedBeforeThePin()
        {
            var fake = new FakeSunshine();
            fake.Clients.Add(new KeyValuePair<string, string>(Thor, "old-0001"));
            fake.Clients.Add(new KeyValuePair<string, string>("Steam Deck (ffff0000)", "deck-0001"));
            A.Null(Pair(fake), "pairing error");
            var unpair = fake.IndexOf("POST /api/clients/unpair {\"uuid\":\"old-0001\"}");
            var pin = fake.IndexOf("POST /api/pin");
            A.True(unpair >= 0, "the old entry was unpaired: " + string.Join(" | ", fake.Calls));
            A.True(unpair < pin, "before the PIN went in: " + string.Join(" | ", fake.Calls));
            A.Eq("new-0001", string.Join(",", fake.Named(Thor)), "only the new entry for this Thor is left");
            A.Eq(1, fake.Named("Steam Deck (ffff0000)").Count, "another device's entry stays");
        }

        [Test]
        public static void EveryDuplicateOfThisThorGoes()
        {
            var fake = new FakeSunshine();
            fake.Clients.Add(new KeyValuePair<string, string>(Thor, "old-0001"));
            fake.Clients.Add(new KeyValuePair<string, string>(Thor, "old-0002"));
            A.Null(Pair(fake));
            A.Eq("new-0001", string.Join(",", fake.Named(Thor)));
        }

        [Test]
        public static void AnOldEntryThatStayedIsRemovedAfterTheSuccess()
        {
            var fake = new FakeSunshine();
            fake.Clients.Add(new KeyValuePair<string, string>(Thor, "old-0001"));
            fake.StickyOnce.Add("old-0001");
            A.Null(Pair(fake));
            var pin = fake.IndexOf("POST /api/pin");
            A.True(fake.Calls.Skip(pin + 1).Any(c => c.StartsWith("POST /api/clients/unpair {\"uuid\":\"old-0001\"}")), "tried again after: " + string.Join(" | ", fake.Calls));
            A.Eq("new-0001", string.Join(",", fake.Named(Thor)), "the new entry is never the one removed");
        }

        [Test]
        public static void ListFailingStillPairsAsBefore()
        {
            var fake = new FakeSunshine { ListFails = true };
            A.Null(Pair(fake), "pairing error");
            A.True(fake.IndexOf("POST /api/pin") >= 0, "the PIN still went in");
            A.True(fake.IndexOf("POST /api/clients/unpair") < 0, "nothing unpaired");
        }

        [Test]
        public static void NothingStaleNothingUnpaired()
        {
            var fake = new FakeSunshine();
            fake.Clients.Add(new KeyValuePair<string, string>("Steam Deck (ffff0000)", "deck-0001"));
            A.Null(Pair(fake));
            A.True(fake.IndexOf("POST /api/clients/unpair") < 0, string.Join(" | ", fake.Calls));
        }

        [Test]
        public static void ARenamedThorIsTheSameDeviceByItsId()
        {
            var same = new Func<string, bool>(n => AppController.IsSunshineClientOf(n, "abcd1234-5678", "AYN Thor"));
            A.True(same(Thor));
            A.True(same("Kitchen Thor (abcd1234)"), "renamed since");
            A.False(same("AYN Thor (ffff0000)"), "another Thor with the same name");
            A.False(same("abcd1234"), "no id part");
            A.False(AppController.IsSunshineClientOf("AYN Thor ()", "", "AYN Thor"), "no id: never by the empty suffix");

            var fake = new FakeSunshine();
            fake.Clients.Add(new KeyValuePair<string, string>("Kitchen Thor (abcd1234)", "old-0001"));
            fake.Clients.Add(new KeyValuePair<string, string>("AYN Thor (ffff0000)", "other-0001"));
            A.Null(Pair(fake, same));
            A.Eq(0, fake.Named("Kitchen Thor (abcd1234)").Count, "the renamed old entry went");
            A.Eq(1, fake.Named("AYN Thor (ffff0000)").Count, "the other Thor stayed");
        }
    }
}
