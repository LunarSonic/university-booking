package ru.universitybooking.graph;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.tinkerpop.gremlin.driver.Client;
import org.apache.tinkerpop.gremlin.driver.Result;
import org.springframework.stereotype.Service;
import ru.universitybooking.dto.BetweennessDto;
import ru.universitybooking.dto.CyclePathDto;
import ru.universitybooking.dto.ImportResult;
import ru.universitybooking.dto.ProfileResult;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;

@Slf4j
@Service
@RequiredArgsConstructor
public class GraphTraversalService {

    private final Client gremlinClient;

    private static final long PERF_BASE_ID = 9000000L;

    public List<CyclePathDto> findCycles(int maxLength) {
        if (maxLength < 2) throw new IllegalArgumentException("maxLength must be >= 2");
        List<CyclePathDto> result = new ArrayList<>();
        for (int k = 2; k <= maxLength; k++) {
            String script = String.format(
                    "g.V().hasLabel('service').as('start')" +
                    ".repeat(out('requires').simplePath()).times(%d)" +
                    ".where(out('requires').where(eq('start')))" +
                    ".path().by('sourceId')" +
                    ".map { p -> p.get().objects().collect { it } }" +
                    ".limit(50).toList()",
                    k - 1);
            try {
                List<Result> results = gremlinClient.submit(script).all().get();
                for (Result r : results) {
                    @SuppressWarnings("unchecked")
                    List<Object> path = (List<Object>) r.getObject();
                    List<Long> ids = path.stream()
                            .map(o -> ((Number) o).longValue())
                            .toList();
                    result.add(new CyclePathDto(k, ids));
                }
            } catch (Exception e) {
                log.warn("findCycles: ошибка для длины {}: {}", k, e.getMessage());
            }
        }
        return result;
    }

    public List<BetweennessDto> betweennessCentrality() throws ExecutionException, InterruptedException {
        String script = """
                import org.apache.tinkerpop.gremlin.tinkergraph.structure.TinkerGraph
                import org.apache.tinkerpop.gremlin.structure.T
                import org.apache.tinkerpop.gremlin.process.computer.traversal.step.map.ShortestPath
                import org.apache.tinkerpop.gremlin.structure.Direction
                def tg = TinkerGraph.open()
                def idMap    = [:]
                def nameMap  = [:]
                def vidToSid = [:] 
                g.V().hasLabel('service').project('sid','sname').by('sourceId').by('name').toList().each { m ->
                    def v = tg.addVertex(T.label, 'service', 'sourceId', m.sid, 'name', m.sname)
                    idMap[m.sid]     = v
                    nameMap[m.sid]   = m.sname
                    vidToSid[v.id()] = m.sid
                }
                if (idMap.isEmpty()) { tg.close(); return [] }
                g.E().hasLabel('requires')
                    .project('f','t').by(outV().values('sourceId')).by(inV().values('sourceId'))
                    .toList().each { m ->
                        def fv = idMap[m.f]; def tv = idMap[m.t]
                        if (fv && tv) fv.addEdge('requires', tv)
                    }
                def bc = [:]
                idMap.keySet().each { id -> bc[id] = 0.0 }
                tg.traversal().withComputer().V().shortestPath().with(ShortestPath.edges, Direction.OUT).toList().each { path ->
                    def objs = path.objects()
                    for (int i = 1; i < objs.size() - 1; i++) {
                        def sid = vidToSid[objs[i].id()]
                        if (sid != null && bc[sid] != null) bc[sid] += 1.0
                    }
                }
                tg.close()
                idMap.keySet().collect { id -> [id: id, name: nameMap[id], centrality: bc[id]] }
                    .sort { -it.centrality }
                """;

        List<Result> results = gremlinClient.submit(script).all().get();
        return results.stream()
                .map(r -> {
                    @SuppressWarnings("unchecked")
                    Map<Object, Object> m = (Map<Object, Object>) r.getObject();
                    long id = ((Number) m.get("id")).longValue();
                    String name = String.valueOf(m.get("name"));
                    double centrality = ((Number) m.get("centrality")).doubleValue();
                    return new BetweennessDto(id, name, centrality);
                })
                .toList();
    }

    public ProfileResult profileQuery() throws ExecutionException, InterruptedException {
        String script = "g.V().has('service','sourceId',1L).out('requires').in('requires').profile().next()";
        List<Result> results = gremlinClient.submit(script).all().get();
        String raw = results.isEmpty() ? "(no results)" : results.get(0).getObject().toString();
        return new ProfileResult(script, raw);
    }

    public void addRequires(Long fromServiceId, Long toServiceId) throws ExecutionException, InterruptedException {
        String script = "g.V().has('service','sourceId',fid).as('a')" +
                ".V().has('service','sourceId',tid)" +
                ".coalesce(__.in('requires').where(eq('a'))," +
                "    addE('requires').from('a').property('addedAt',ts)" +
                ").iterate()";
        gremlinClient.submit(script, Map.of(
                "fid", fromServiceId, "tid", toServiceId,
                "ts", Instant.now().toString())).all().get();
    }

    public void removeRequires(Long fromServiceId, Long toServiceId) throws ExecutionException, InterruptedException {
        String script = "g.V().has('service','sourceId',fid)" +
                ".outE('requires').where(inV().has('service','sourceId',tid))" +
                ".drop().iterate()";
        gremlinClient.submit(script, Map.of("fid", fromServiceId, "tid", toServiceId)).all().get();
    }


    public ImportResult batchImport(int vertexCount, int edgeCount) {
        long start = System.currentTimeMillis();
        int batchSize = 100;
        int successVertices = 0, successEdges = 0;
        List<String> errors = new ArrayList<>();

        for (int i = 0; i < vertexCount; i += batchSize) {
            int end = Math.min(i + batchSize, vertexCount);
            long baseId = PERF_BASE_ID + i;
            String script = String.format(
                    "(%d..<%d).each { j -> g.addV('service')" +
                    ".property('sourceId', %dL + j)" +
                    ".property('name', 'perf-' + j)" +
                    ".property('active', true).iterate() }; 'done'",
                    0, end - i, baseId);
            try {
                gremlinClient.submit(script).all().get();
                successVertices += (end - i);
            } catch (Exception e) {
                errors.add("vertex-batch@" + i + ": " + e.getMessage());
            }
        }
        for (int i = 0; i < edgeCount; i += batchSize) {
            int end = Math.min(i + batchSize, edgeCount);
            String script = String.format(
                    "(%d..<%d).each { j -> " +
                    "def fid = %dL + ((j + %d) %% %d); " +
                    "def tid = %dL + ((j + %d + 1) %% %d); " +
                    "g.V().has('service','sourceId',fid).as('a')" +
                    ".V().has('service','sourceId',tid)" +
                    ".addE('requires').from('a').iterate() }; 'done'",
                    0, end - i,
                    PERF_BASE_ID, i, vertexCount,
                    PERF_BASE_ID, i, vertexCount);
            try {
                gremlinClient.submit(script).all().get();
                successEdges += (end - i);
            } catch (Exception e) {
                errors.add("edge-batch@" + i + ": " + e.getMessage());
            }
        }
        long elapsedMs = System.currentTimeMillis() - start;
        double vPerSec = elapsedMs > 0 ? successVertices * 1000.0 / elapsedMs : 0;
        double ePerSec = elapsedMs > 0 ? successEdges * 1000.0 / elapsedMs : 0;
        return new ImportResult(successVertices, successEdges, elapsedMs, vPerSec, ePerSec, errors);
    }

    public long cleanupPerfVertices() throws ExecutionException, InterruptedException {
        String count = "g.V().hasLabel('service').has('sourceId', gte(9000000L)).count().next()";
        long dropped = ((Number) gremlinClient.submit(count).all().get().get(0).getObject()).longValue();
        gremlinClient.submit(
                "g.V().hasLabel('service').has('sourceId', gte(9000000L)).drop().iterate()"
        ).all().get();
        return dropped;
    }
}
