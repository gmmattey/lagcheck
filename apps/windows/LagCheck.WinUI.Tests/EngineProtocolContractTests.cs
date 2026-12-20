using System.Collections.Concurrent;
using System.Text.Json;
using System.Threading.Channels;
using LagCheck.WinUI.Diagnostic;
using Xunit;

namespace LagCheck.WinUI.Tests;

public sealed class EngineProtocolContractTests
{
    [Fact]
    public void Version_is_lagcheck_engine_v2()
    {
        Assert.Equal("lagcheck-engine-v2", EngineProtocol.Version);
        Assert.False(string.IsNullOrWhiteSpace(EngineProtocol.ClientVersion));
    }

    [Fact]
    public void Deserializes_hello_v2_with_capabilities()
    {
        const string json = "{\"type\":\"hello\",\"protocol\":\"lagcheck-engine-v2\",\"engine\":\"kotlin-jvm\",\"capabilities\":[\"catalog-v2\",\"quick-check\",\"xray-cable\",\"history-v2\",\"duel\"]}";
        var msg = JsonSerializer.Deserialize<EngineWireMessage>(json, EngineProtocol.Json);
        Assert.NotNull(msg);
        Assert.Equal("hello", msg.Type);
        Assert.Equal("lagcheck-engine-v2", msg.Protocol);
        Assert.Equal("kotlin-jvm", msg.Engine);
        Assert.NotNull(msg.Capabilities);
        Assert.Contains("xray-cable", msg.Capabilities);
    }

    [Fact]
    public void Deserializes_progress_with_live_jitter_and_load_delta()
    {
        const string json = "{\"type\":\"progress\",\"sessionId\":\"sess-123\",\"mode\":\"complete\",\"phase\":\"load\",\"ratio\":0.75,\"latestPingMs\":18.4,\"liveJitterMs\":1.8,\"liveLoadDeltaMs\":4.2,\"regionId\":\"sa-east-1\",\"regionLabel\":\"São Paulo\"}";
        var msg = JsonSerializer.Deserialize<EngineWireMessage>(json, EngineProtocol.Json);
        Assert.NotNull(msg);
        Assert.Equal("progress", msg.Type);
        Assert.Equal("sess-123", msg.SessionId);
        Assert.Equal("complete", msg.Mode);
        Assert.Equal("load", msg.Phase);
        Assert.Equal(0.75, msg.Ratio);
        Assert.Equal(18.4, msg.LatestPingMs);
        Assert.Equal(1.8, msg.LiveJitterMs);
        Assert.Equal(4.2, msg.LiveLoadDeltaMs);
        Assert.Equal("São Paulo", msg.RegionLabel);

        var progress = new DiagnosticProgress(
            msg.SessionId!,
            msg.Phase ?? "rest",
            msg.Ratio ?? 0,
            msg.LatestPingMs,
            msg.LiveJitterMs,
            msg.LiveLoadDeltaMs,
            msg.RegionId,
            msg.Mode ?? "complete",
            msg.Stage,
            msg.RegionLabel);

        Assert.Equal(1.8, progress.LiveJitterMs);
        Assert.Equal(4.2, progress.LiveLoadDeltaMs);
    }

    [Fact]
    public void Deserializes_result_with_load_metrics_and_proofs()
    {
        const string json = """
            {"type":"result","sessionId":"sess-456","mode":"complete","status":"completed","verdict":"ready","score":94,"headline":"Pronto para ranked","subtitle":"Rota estável","primaryWeight":"Nenhum problema","suitableUses":["Ranked"],"gameId":"fortnite","gameTitle":"Fortnite","effectivePlatform":"pc","isEstimate":false,"observedTransport":"ethernet","pingMs":15.2,"jitterMs":0.8,"packetLossPercentage":0.0,"worstSpikeMs":21.0,"p95Ms":19.0,"p99Ms":21.0,"plannedCount":60,"validResponseCount":60,"timeoutCount":0,"invalidResponseCount":0,"loadMeasured":true,"loadTransfer":"MEASURED","loadDeltaMs":2.5,"loadTier":"optimal","bufferbloatGrade":"A","regionId":"sa-east-1","regionLabel":"São Paulo","whatItProves":["Caminho estável"],"whatItDoesNotProve":["Servidor da partida"]}
            """;
        var msg = JsonSerializer.Deserialize<EngineWireMessage>(json, EngineProtocol.Json);
        Assert.NotNull(msg);
        Assert.Equal("result", msg.Type);
        Assert.Equal("ready", msg.Verdict);
        Assert.Equal(94, msg.Score);
        Assert.Equal(15.2, msg.PingMs);
        Assert.Equal(2.5, msg.LoadDeltaMs);
        Assert.Equal("optimal", msg.LoadTier);
        Assert.Equal("ethernet", msg.ObservedTransport);
        Assert.Equal(60, msg.ValidResponseCount);
        Assert.NotNull(msg.WhatItProves);
        Assert.NotNull(msg.WhatItDoesNotProve);
    }

    [Fact]
    public void DiagnosticResult_retains_gameId()
    {
        var result = new DiagnosticResult(
            SessionId: "sess-789",
            Status: "completed",
            Verdict: "ready",
            Score: 92,
            PingMs: 14.0,
            JitterMs: 1.0,
            PacketLossPercentage: 0.0,
            WorstSpikeMs: 19.0,
            LoadMeasured: true,
            RegionId: "sa-east-1",
            ProfileId: "BattleRoyaleCompetitive",
            AbortReason: null,
            LatencySeries: [14.0, 15.0],
            GameId: "warzone");

        Assert.Equal("warzone", result.GameId);
        Assert.Equal("ready", result.Verdict);
    }

    [Fact]
    public async Task ConnectAsync_sends_hello_with_clientVersion_and_validates_v2_protocol()
    {
        var transport = new FakeEngineTransport();
        var monitor = new FakeEnvironmentMonitor(new NetworkEnvironmentSnapshot("ethernet", false, "192.168.1.1", "192.168.1.25", "eth0"));
        await using var client = new DiagnosticEngineClient(transport, monitor);

        transport.OnCommand("hello", (cmd, _) =>
        {
            var reqId = cmd.GetProperty("requestId").GetString();
            var clientVersion = cmd.GetProperty("clientVersion").GetString();
            Assert.False(string.IsNullOrWhiteSpace(clientVersion));
            transport.EnqueueOutput($$"""{"type":"hello","requestId":"{{reqId}}","protocol":"lagcheck-engine-v2","engine":"kotlin-jvm","capabilities":["catalog-v2","quick-check","xray-cable"]}""");
        });

        var hello = await client.ConnectAsync();
        Assert.Equal("lagcheck-engine-v2", hello.Protocol);
        Assert.Contains("xray-cable", hello.Capabilities!);
    }

    [Fact]
    public async Task ConnectAsync_rejects_v1_protocol_mismatch()
    {
        var transport = new FakeEngineTransport();
        var monitor = new FakeEnvironmentMonitor(NetworkEnvironmentSnapshot.Unknown);
        await using var client = new DiagnosticEngineClient(transport, monitor);

        transport.OnCommand("hello", (cmd, _) =>
        {
            var reqId = cmd.GetProperty("requestId").GetString();
            transport.EnqueueOutput($$"""{"type":"hello","requestId":"{{reqId}}","protocol":"lagcheck-engine-v1","engine":"kotlin-jvm"}""");
        });

        var ex = await Assert.ThrowsAsync<DiagnosticEngineException>(() => client.ConnectAsync());
        Assert.Equal("PROTOCOL_MISMATCH", ex.Code);
    }

    [Fact]
    public async Task StartCompleteAsync_sends_environment_from_sensor_and_returns_inconclusive_result_without_score()
    {
        var transport = new FakeEngineTransport();
        var env = new NetworkEnvironmentSnapshot("ethernet", false, "192.168.0.1", "192.168.0.23", "nic-1");
        var monitor = new FakeEnvironmentMonitor(env);
        await using var client = new DiagnosticEngineClient(transport, monitor);

        EnqueueHelloV2(transport);
        JsonElement? capturedEnv = null;
        string? capturedMode = null;

        transport.OnCommand("start", (cmd, _) =>
        {
            capturedMode = cmd.GetProperty("mode").GetString();
            capturedEnv = cmd.GetProperty("environment").Clone();
            var sessionId = cmd.GetProperty("sessionId").GetString()!;
            transport.EnqueueOutput($$"""{"type":"started","requestId":"{{cmd.GetProperty("requestId").GetString()}}","sessionId":"{{sessionId}}","protocol":"lagcheck-engine-v2","mode":"complete","gameId":"generic-gaming","effectivePlatform":"pc","isEstimate":false}""");
            transport.EnqueueOutput($$"""{"type":"result","sessionId":"{{sessionId}}","mode":"complete","status":"inconclusive","verdict":"inconclusive","headline":"— INCONCLUSIVO","subtitle":"Faltaram respostas","primaryWeight":"Amostra insuficiente","suitableUses":[],"gameId":"generic-gaming","gameTitle":"Conexão Geral","effectivePlatform":"pc","isEstimate":false,"observedTransport":"ethernet","regionId":"sa-east-1","regionLabel":"São Paulo","regionSource":"nearby","regionIsGameScope":false,"plannedCount":60,"validResponseCount":11,"timeoutCount":49,"invalidResponseCount":0,"outOfOrderCount":0,"outOfOrderRatePercentage":0.0,"spikePattern":"NONE","loadMeasured":false,"loadTransfer":"NOT_RUN","latencySeries":[],"findings":[],"recommendations":[],"inconclusiveReason":"INSUFFICIENT_UDP_RESPONSES","whatItProves":["Faltaram respostas"],"whatItDoesNotProve":["Qualidade da rede"],"ruleVersions":{"readiness":"readiness-v3.0"},"capturedAtEpochMs":1700000000000}""");
        });

        var result = await client.StartCompleteAsync(null, consentGiven: false);

        Assert.Equal("complete", capturedMode);
        Assert.NotNull(capturedEnv);
        Assert.Equal("ethernet", capturedEnv!.Value.GetProperty("transportType").GetString());
        Assert.False(capturedEnv.Value.GetProperty("isMetered").GetBoolean());
        Assert.Equal("192.168.0.1", capturedEnv.Value.GetProperty("gatewayAddress").GetString());
        Assert.Equal("192.168.0.23", capturedEnv.Value.GetProperty("localIp").GetString());

        Assert.Equal("inconclusive", result.Status);
        Assert.Equal("inconclusive", result.Verdict);
        Assert.Null(result.Score);
        Assert.Null(result.PingMs);
        Assert.Equal(11, result.ValidResponseCount);
        Assert.Equal(60, result.PlannedCount);
    }

    [Fact]
    public async Task NetworkChanged_during_active_check_sends_cancel_with_network_changed_reason()
    {
        var transport = new FakeEngineTransport();
        var monitor = new FakeEnvironmentMonitor(new NetworkEnvironmentSnapshot("ethernet", false, "192.168.0.1", "192.168.0.23", "eth0"));
        await using var client = new DiagnosticEngineClient(transport, monitor);

        EnqueueHelloV2(transport);
        var startReady = new TaskCompletionSource();
        string? cancelReason = null;

        transport.OnCommand("start", (_, _) => startReady.TrySetResult());
        transport.OnCommand("cancel", (cmd, _) =>
        {
            var sessionId = cmd.GetProperty("sessionId").GetString()!;
            cancelReason = cmd.GetProperty("reason").GetString();
            transport.EnqueueOutput($$"""{"type":"cancelled","requestId":"{{cmd.GetProperty("requestId").GetString()}}","sessionId":"{{sessionId}}","reason":"{{cancelReason}}"}""");
            transport.EnqueueOutput($$"""{"type":"error","sessionId":"{{sessionId}}","code":"CANCELLED","message":"Medição cancelada"}""");
        });

        var runTask = client.StartCompleteAsync("fortnite", "Fortnite");
        await startReady.Task;

        monitor.EmitNetworkChanged(new NetworkEnvironmentSnapshot("wifi", false, "10.0.0.1", "10.0.0.5", "wifi0"));

        var ex = await Assert.ThrowsAsync<DiagnosticEngineException>(() => runTask);
        Assert.Equal("CANCELLED", ex.Code);
        Assert.Equal("network_changed", cancelReason);
        Assert.Equal("network_changed", ex.Reason);
    }

    [Fact]
    public async Task PowerSuspended_during_active_local_diagnostics_sends_diagnostics_cancel_with_power_suspended()
    {
        var transport = new FakeEngineTransport();
        var monitor = new FakeEnvironmentMonitor(new NetworkEnvironmentSnapshot("ethernet", false, "192.168.0.1", "192.168.0.23", "eth0"));
        await using var client = new DiagnosticEngineClient(transport, monitor);

        EnqueueHelloV2(transport);
        var diagStarted = new TaskCompletionSource();
        string? cancelCommand = null;
        string? cancelReason = null;

        transport.OnCommand("diagnostics.local.start", (cmd, _) =>
        {
            var env = cmd.GetProperty("environment");
            Assert.Equal("ethernet", env.GetProperty("transportType").GetString());
            Assert.Equal("192.168.0.1", env.GetProperty("gatewayAddress").GetString());
            diagStarted.TrySetResult();
        });
        transport.OnCommand("diagnostics.cancel", (cmd, _) =>
        {
            cancelCommand = cmd.GetProperty("type").GetString();
            cancelReason = cmd.GetProperty("reason").GetString();
            var sessionId = cmd.GetProperty("sessionId").GetString()!;
            transport.EnqueueOutput($$"""{"type":"diagnostics.cancelled","requestId":"{{cmd.GetProperty("requestId").GetString()}}","sessionId":"{{sessionId}}","reason":"{{cancelReason}}"}""");
            transport.EnqueueOutput($$"""{"type":"error","sessionId":"{{sessionId}}","code":"CANCELLED","message":"Medição cancelada"}""");
        });

        var diagTask = client.StartLocalDiagnosticsAsync();
        await diagStarted.Task;

        monitor.EmitPowerSuspended();

        var ex = await Assert.ThrowsAsync<DiagnosticEngineException>(() => diagTask);
        Assert.Equal("CANCELLED", ex.Code);
        Assert.Equal("diagnostics.cancel", cancelCommand);
        Assert.Equal("power_suspended", cancelReason);
        Assert.Equal("power_suspended", ex.Reason);
    }

    [Fact]
    public async Task StartQuickAsync_never_triggers_complete_ResultReceived()
    {
        var transport = new FakeEngineTransport();
        var monitor = new FakeEnvironmentMonitor(new NetworkEnvironmentSnapshot("wifi", false, "192.168.1.1", "192.168.1.50", "wifi0"));
        await using var client = new DiagnosticEngineClient(transport, monitor);

        EnqueueHelloV2(transport);
        var completeResultFired = false;
        client.ResultReceived += (_, _) => completeResultFired = true;

        transport.OnCommand("start", (cmd, _) =>
        {
            var sessionId = cmd.GetProperty("sessionId").GetString()!;
            Assert.Equal("quick", cmd.GetProperty("mode").GetString());
            transport.EnqueueOutput($$$"""{"type":"result","sessionId":"{{{sessionId}}}","mode":"quick","status":"completed","gameId":"generic-gaming","gameTitle":"Conexão Geral","effectivePlatform":"pc","isEstimate":false,"observedTransport":"wifi","regionId":"sa-east-1","regionLabel":"São Paulo","timedOut":false,"validRouteResponseCount":20,"routeReading":{"p50Ms":18.0,"maxMs":31.0,"jitterMs":2.0,"validCount":20,"plannedCount":20,"sufficient":true}}""");
        });

        var quick = await client.StartQuickAsync(null);
        Assert.Equal("completed", quick.Status);
        Assert.Equal(18.0, quick.RouteReading?.P50Ms);
        Assert.False(completeResultFired);
    }

    [Fact]
    public async Task CatalogSnapshotV2_and_QuickAccess_and_RegionDecide_deserialize_from_wire()
    {
        var transport = new FakeEngineTransport();
        var monitor = new FakeEnvironmentMonitor(NetworkEnvironmentSnapshot.Unknown);
        await using var client = new DiagnosticEngineClient(transport, monitor);

        EnqueueHelloV2(transport);
        transport.OnCommand("catalog.snapshot", (cmd, _) =>
        {
            var reqId = cmd.GetProperty("requestId").GetString();
            transport.EnqueueOutput($$"""{"type":"catalog.snapshot","requestId":"{{reqId}}","status":"ready","revision":42,"fetchedAtEpochMs":1700000000000,"ageSeconds":5,"totalGames":1,"offset":0,"games":[{"id":"fortnite","igdbId":1905,"name":"Fortnite","category":"Battle Royale","platformKeys":["pc","playstation"],"coverPath":"C:\\cache\\fortnite.jpg","coverCredit":"IGDB","confirmedRegions":["sa-east-1"],"suggestedRegions":[],"manualRegion":false,"isPcNative":true}],"regions":[{"id":"sa-east-1","area":"SA","label":"São Paulo","lat":-23.55,"lon":-46.63}]}""");
        });
        transport.OnCommand("region.decide", (cmd, _) =>
        {
            var reqId = cmd.GetProperty("requestId").GetString();
            transport.EnqueueOutput($$"""{"type":"region.decide","requestId":"{{reqId}}","gameId":"apex","ask":true,"source":"ask","regionIds":["sa-east-1"],"manualRegion":true,"suggestedOption":false,"groups":[{"area":"SA","name":"América do Sul","regions":[{"id":"sa-east-1","label":"São Paulo","lat":-23.55,"lon":-46.63}]}]}""");
        });

        var catalog = await client.GetCatalogSnapshotV2Async();
        Assert.Equal("ready", catalog.Status);
        Assert.Single(catalog.Games);
        Assert.Equal("IGDB", catalog.Games[0].CoverCredit);
        Assert.Equal("São Paulo", catalog.Games[0].RegionLabel);

        var decision = await client.DecideRegionAsync("apex");
        Assert.True(decision.Ask);
        Assert.True(decision.ManualRegion);
        Assert.Single(decision.Groups);
    }

    [Fact]
    public async Task ResolveCatalogArtworkAsync_emits_CatalogArtworkReceived_for_matching_requestId()
    {
        var transport = new FakeEngineTransport();
        var monitor = new FakeEnvironmentMonitor(NetworkEnvironmentSnapshot.Unknown);
        await using var client = new DiagnosticEngineClient(transport, monitor);

        EnqueueHelloV2(transport);
        var received = new List<EngineCatalogArtworkItem>();
        client.CatalogArtworkReceived += (_, item) => received.Add(item);

        transport.OnCommand("catalog.artwork.resolve", (cmd, _) =>
        {
            var reqId = cmd.GetProperty("requestId").GetString();
            transport.EnqueueOutput($$"""{"type":"catalog.artwork.resolving","requestId":"{{reqId}}","count":2}""");
            transport.EnqueueOutput($$"""{"type":"catalog.artwork","requestId":"{{reqId}}","id":"fortnite","coverPath":"C:\\cache\\fortnite.jpg","widePath":"C:\\cache\\fortnite_wide.jpg"}""");
            transport.EnqueueOutput($$"""{"type":"catalog.artwork.resolved","requestId":"{{reqId}}","count":2,"available":1}""");
        });

        var result = await client.ResolveCatalogArtworkAsync(["fortnite", "valorant"]);

        Assert.Equal(2, result.Count);
        Assert.Equal(1, result.Available);
        var artwork = Assert.Single(received);
        Assert.Equal("fortnite", artwork.Id);
        Assert.Equal(@"C:\cache\fortnite.jpg", artwork.CoverPath);
        Assert.Equal(@"C:\cache\fortnite_wide.jpg", artwork.WidePath);
    }

    [Fact]
    public async Task ResolveLibraryArtworkAsync_and_RefreshLibraryArtworkAsync_emit_LibraryArtworkReceived_and_strip_remote_urls()
    {
        var transport = new FakeEngineTransport();
        var monitor = new FakeEnvironmentMonitor(NetworkEnvironmentSnapshot.Unknown);
        await using var client = new DiagnosticEngineClient(transport, monitor);

        EnqueueHelloV2(transport);
        var received = new List<EngineLibraryArtworkItem>();
        client.LibraryArtworkReceived += (_, item) => received.Add(item);

        var snapPayload = """{"isScanning":false,"hasScanned":true,"games":[{"id":"steam_730","title":"Counter-Strike 2","platform":"steam","isInstalled":true,"isFavorite":false,"isLaunchable":true,"networkKind":"lagcheckSupported","diagnosticGameId":"cs2","networkLabel":"São Paulo","tags":[],"alsoIds":[]}]}""";

        transport.OnCommand("library.artwork.resolve", (cmd, _) =>
        {
            var reqId = cmd.GetProperty("requestId").GetString();
            transport.EnqueueOutput($$"""{"type":"library.artwork.resolving","requestId":"{{reqId}}","count":1}""");
            transport.EnqueueOutput($$"""{"type":"library.artwork","requestId":"{{reqId}}","id":"steam_730","coverArtworkPath":"C:\\cache\\cs2_cover.jpg","heroArtworkPath":"https://cdn.example.invalid/hero.jpg","logoArtworkPath":"C:\\cache\\cs2_logo.png"}""");
            transport.EnqueueOutput($$"""{"type":"library.artwork.resolved","requestId":"{{reqId}}","count":1,"available":1}""");
        });
        transport.OnCommand("library.artwork.refresh", (cmd, _) =>
        {
            var reqId = cmd.GetProperty("requestId").GetString();
            transport.EnqueueOutput($$"""{"type":"library.artwork","requestId":"{{reqId}}","id":"steam_730","coverArtworkPath":"C:\\cache\\cs2_cover_v2.jpg","heroArtworkPath":"C:\\cache\\cs2_hero.jpg"}""");
        });
        transport.OnCommand("library.snapshot", (cmd, _) =>
        {
            var reqId = cmd.GetProperty("requestId").GetString();
            transport.EnqueueOutput($$$"""{"type":"library.snapshot","requestId":"{{{reqId}}}","snapshot":{{{snapPayload}}}}""");
        });

        await client.ResolveLibraryArtworkAsync(["steam_730"]);
        await client.RefreshLibraryArtworkAsync("steam_730");

        Assert.Equal(2, received.Count);
        Assert.Equal("steam_730", received[0].Id);
        Assert.Equal(@"C:\cache\cs2_cover.jpg", received[0].CoverArtworkPath);
        Assert.Null(received[0].HeroArtworkPath);
        Assert.Equal(@"C:\cache\cs2_logo.png", received[0].LogoArtworkPath);

        Assert.Equal(@"C:\cache\cs2_cover_v2.jpg", received[1].CoverArtworkPath);
        Assert.Equal(@"C:\cache\cs2_hero.jpg", received[1].HeroArtworkPath);
        Assert.Null(received[1].LogoArtworkPath);
    }

    [Fact]
    public async Task Artwork_resolve_enforces_limit_of_8_for_library_and_12_for_catalog()
    {
        var transport = new FakeEngineTransport();
        var monitor = new FakeEnvironmentMonitor(NetworkEnvironmentSnapshot.Unknown);
        await using var client = new DiagnosticEngineClient(transport, monitor);

        EnqueueHelloV2(transport);
        transport.OnCommand("library.artwork.resolve", (cmd, _) =>
        {
            var reqId = cmd.GetProperty("requestId").GetString();
            var count = cmd.GetProperty("ids").GetArrayLength();
            transport.EnqueueOutput($$"""{"type":"library.artwork.resolved","requestId":"{{reqId}}","count":{{count}},"available":0}""");
        });
        transport.OnCommand("library.snapshot", (cmd, _) =>
        {
            var reqId = cmd.GetProperty("requestId").GetString();
            transport.EnqueueOutput($$$"""{"type":"library.snapshot","requestId":"{{{reqId}}}","snapshot":{"isScanning":false,"hasScanned":true,"games":[]}}""");
        });
        transport.OnCommand("catalog.artwork.resolve", (cmd, _) =>
        {
            var reqId = cmd.GetProperty("requestId").GetString();
            var count = cmd.GetProperty("ids").GetArrayLength();
            transport.EnqueueOutput($$"""{"type":"catalog.artwork.resolved","requestId":"{{reqId}}","count":{{count}},"available":0}""");
        });

        var eightLibIds = Enumerable.Range(1, 8).Select(i => $"steam_{i}").ToArray();
        var nineLibIds = Enumerable.Range(1, 9).Select(i => $"steam_{i}").ToArray();
        var libOk = await client.ResolveLibraryArtworkAsync(eightLibIds);
        Assert.True(libOk.Succeeded);
        var libErr = await Assert.ThrowsAsync<DiagnosticEngineException>(() => client.ResolveLibraryArtworkAsync(nineLibIds));
        Assert.Equal("INVALID_ARTWORK_REQUEST", libErr.Code);

        var twelveCatIds = Enumerable.Range(1, 12).Select(i => $"game-{i}").ToArray();
        var thirteenCatIds = Enumerable.Range(1, 13).Select(i => $"game-{i}").ToArray();
        var catOk = await client.ResolveCatalogArtworkAsync(twelveCatIds);
        Assert.Equal(12, catOk.Count);
        var catErr = await Assert.ThrowsAsync<DiagnosticEngineException>(() => client.ResolveCatalogArtworkAsync(thirteenCatIds));
        Assert.Equal("INVALID_ARTWORK_REQUEST", catErr.Code);
    }

    [Fact]
    public async Task CreateDuelAsync_and_EncodeQrAsync_validate_qr_matrix()
    {
        var transport = new FakeEngineTransport();
        var monitor = new FakeEnvironmentMonitor(NetworkEnvironmentSnapshot.Unknown);
        await using var client = new DiagnosticEngineClient(transport, monitor);

        EnqueueHelloV2(transport);

        var rows = Enumerable.Repeat(new string('1', 21), 21).ToArray();
        var rowsJson = JsonSerializer.Serialize(rows);
        transport.OnCommand("duel.create", (cmd, _) =>
        {
            var reqId = cmd.GetProperty("requestId").GetString();
            transport.EnqueueOutput($$$"""{"type":"duel.create","requestId":"{{{reqId}}}","webUrl":"https://lagcheck.signallq.com/vs?g=cs2","customSchemeUrl":"lagcheck://vs?g=cs2","discordText":"Pronto","expiresAtEpochMs":1765001800000,"qr":{"size":21,"rows":{{{rowsJson}}}}}""");
        });
        transport.OnCommand("qr.encode", (cmd, _) =>
        {
            var reqId = cmd.GetProperty("requestId").GetString();
            var content = cmd.GetProperty("content").GetString();
            if (content == "bad")
            {
                transport.EnqueueOutput($$$"""{"type":"qr.encode","requestId":"{{{reqId}}}","content":"bad","qr":{"size":10,"rows":["101"]}}""");
            }
            else
            {
                transport.EnqueueOutput($$$"""{"type":"qr.encode","requestId":"{{{reqId}}}","content":"{{{content}}}","qr":{"size":21,"rows":{{{rowsJson}}}}}""");
            }
        });

        var duel = await client.CreateDuelAsync("sess-1");
        Assert.NotNull(duel.Qr);
        Assert.True(duel.Qr!.IsValid);
        Assert.Equal(21, duel.Qr.Size);

        var encoded = await client.EncodeQrAsync("https://lagcheck.signallq.com");
        Assert.Equal("https://lagcheck.signallq.com", encoded.Content);
        Assert.True(encoded.Qr.IsValid);

        await Assert.ThrowsAsync<DiagnosticEngineException>(() => client.EncodeQrAsync("bad"));
    }

    [Fact]
    public async Task CancelAsync_sends_single_cancel_with_reason_and_does_not_raise_EngineFaulted()
    {
        var transport = new FakeEngineTransport();
        var monitor = new FakeEnvironmentMonitor(new NetworkEnvironmentSnapshot("ethernet", false, "192.168.0.1", "192.168.0.23", "eth0"));
        await using var client = new DiagnosticEngineClient(transport, monitor);

        EnqueueHelloV2(transport);
        var faulted = new List<DiagnosticEngineException>();
        client.EngineFaulted += (_, err) => faulted.Add(err);

        var startSent = new TaskCompletionSource();
        var cancelReasons = new List<string?>();

        transport.OnCommand("start", (_, _) => startSent.TrySetResult());
        transport.OnCommand("cancel", (cmd, _) =>
        {
            var sessionId = cmd.GetProperty("sessionId").GetString()!;
            var reason = cmd.TryGetProperty("reason", out var r) ? r.GetString() : null;
            cancelReasons.Add(reason);
            transport.EnqueueOutput($$"""{"type":"cancelled","requestId":"{{cmd.GetProperty("requestId").GetString()}}","sessionId":"{{sessionId}}","reason":"{{reason}}"}""");
            transport.EnqueueOutput($$"""{"type":"error","sessionId":"{{sessionId}}","code":"CANCELLED","message":"Medição cancelada"}""");
        });

        using var cts = new CancellationTokenSource();
        var startTask = client.StartCompleteAsync("fortnite", "Fortnite", cancellationToken: cts.Token);
        await startSent.Task;

        // Troca de região seguida de cancelamento pelo token não pode enviar um segundo cancel nem disparar toast de erro.
        var switchCancelTask = client.CancelAsync("region_changed");
        cts.Cancel();

        await switchCancelTask;
        var ex = await Assert.ThrowsAsync<DiagnosticEngineException>(() => startTask);

        Assert.Equal("CANCELLED", ex.Code);
        Assert.Equal("region_changed", ex.Reason);
        Assert.Equal(["region_changed"], cancelReasons);
        Assert.Empty(faulted);
    }

    [Fact]
    public async Task Late_SESSION_NOT_FOUND_for_completed_session_does_not_raise_EngineFaulted()
    {
        var transport = new FakeEngineTransport();
        var monitor = new FakeEnvironmentMonitor(new NetworkEnvironmentSnapshot("ethernet", false, "192.168.0.1", "192.168.0.23", "eth0"));
        await using var client = new DiagnosticEngineClient(transport, monitor);

        EnqueueHelloV2(transport);
        var faulted = new List<DiagnosticEngineException>();
        client.EngineFaulted += (_, err) => faulted.Add(err);

        string? capturedSessionId = null;
        transport.OnCommand("start", (cmd, _) =>
        {
            capturedSessionId = cmd.GetProperty("sessionId").GetString()!;
            transport.EnqueueOutput($$"""{"type":"result","sessionId":"{{capturedSessionId}}","mode":"complete","status":"completed","verdict":"ready","score":95,"pingMs":16.0,"jitterMs":1.0,"packetLossPercentage":0.0,"worstSpikeMs":20.0,"loadMeasured":true,"regionId":"sa-east-1","latencySeries":[16.0,17.0],"whatItProves":["UDP"],"whatItDoesNotProve":["Jogo"]}""");
        });

        var result = await client.StartCompleteAsync("fortnite", "Fortnite");
        Assert.Equal("ready", result.Verdict);

        transport.EnqueueOutput($$"""{"type":"error","sessionId":"{{capturedSessionId}}","code":"SESSION_NOT_FOUND","message":"Nenhuma medição ativa"}""");
        await Task.Delay(50);

        Assert.Empty(faulted);
    }

    private static void EnqueueHelloV2(FakeEngineTransport transport)
    {
        transport.OnCommand("hello", (cmd, _) =>
        {
            var reqId = cmd.GetProperty("requestId").GetString();
            transport.EnqueueOutput($$"""{"type":"hello","requestId":"{{reqId}}","protocol":"lagcheck-engine-v2","engine":"kotlin-jvm","capabilities":["catalog-v2","quick-check","xray-cable","history-v2","duel"]}""");
        });
    }

    private sealed class FakeEnvironmentMonitor : ISystemEnvironmentMonitor
    {
        public FakeEnvironmentMonitor(NetworkEnvironmentSnapshot initial) => Current = initial;
        public NetworkEnvironmentSnapshot Current { get; private set; }
        public event EventHandler<NetworkEnvironmentSnapshot>? NetworkChanged;
        public event EventHandler? PowerSuspended;
        public void Start() { }
        public void EmitNetworkChanged(NetworkEnvironmentSnapshot next)
        {
            Current = next;
            NetworkChanged?.Invoke(this, next);
        }
        public void EmitPowerSuspended() => PowerSuspended?.Invoke(this, EventArgs.Empty);
        public void Dispose() { }
    }

    private sealed class FakeEngineTransport : IEngineProcessTransport
    {
        private readonly Channel<string> _stdout = Channel.CreateUnbounded<string>();
        private readonly ConcurrentDictionary<string, Action<JsonElement, FakeEngineTransport>> _handlers = new(StringComparer.Ordinal);
        private bool _running;

        public event EventHandler? Exited;

        public void OnCommand(string type, Action<JsonElement, FakeEngineTransport> handler) => _handlers[type] = handler;
        public void EnqueueOutput(string line) => _stdout.Writer.TryWrite(line);
        public Task<bool> IsRunningAsync() => Task.FromResult(_running);

        public Task StartAsync()
        {
            _running = true;
            return Task.CompletedTask;
        }

        public Task WriteLineAsync(string line, CancellationToken cancellationToken)
        {
            using var doc = JsonDocument.Parse(line);
            var type = doc.RootElement.GetProperty("type").GetString()!;
            if (_handlers.TryGetValue(type, out var handler))
            {
                handler(doc.RootElement.Clone(), this);
            }
            return Task.CompletedTask;
        }

        public async Task<string?> ReadLineAsync(CancellationToken cancellationToken)
        {
            try { return await _stdout.Reader.ReadAsync(cancellationToken).ConfigureAwait(false); }
            catch (ChannelClosedException) { return null; }
        }

        public Task DrainErrorAsync() => Task.CompletedTask;

        public ValueTask DisposeAsync()
        {
            _running = false;
            _stdout.Writer.TryComplete();
            Exited?.Invoke(this, EventArgs.Empty);
            return ValueTask.CompletedTask;
        }
    }
}
