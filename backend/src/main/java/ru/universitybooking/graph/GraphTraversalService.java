package ru.universitybooking.graph;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.tinkerpop.gremlin.driver.Client;
import org.apache.tinkerpop.gremlin.driver.Result;
import org.springframework.stereotype.Service;
import ru.universitybooking.dto.BetweennessDto;
import ru.universitybooking.dto.CyclePathDto;
import ru.universitybooking.dto.ImportResult;
import ru.universitybooking.dto.PageRankDto;
import ru.universitybooking.dto.ProfileResult;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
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
                def vertices = g.V().hasLabel('service').project('id','name').by('sourceId').by('name').toList()
                if (vertices.isEmpty()) { return [] }
                def nameMap = [:]
                def adj = [:]
                vertices.each { m ->
                    def id = ((Number) m.id).longValue()
                    nameMap[id] = m.name
                    adj[id] = []
                }
                g.E().hasLabel('requires').project('f','t').by(outV().values('sourceId')).by(inV().values('sourceId')).toList().each { m ->
                    def f = ((Number) m.f).longValue()
                    def t = ((Number) m.t).longValue()
                    if (adj[f] != null) adj[f] << t
                }
                def nodes = new ArrayList(nameMap.keySet())
                def bc = [:]
                nodes.each { n -> bc[n] = 0.0 }
                nodes.each { s ->
                    def stack = new ArrayDeque()
                    def pred = [:]
                    nodes.each { n -> pred[n] = [] }
                    def sigma = [:]
                    nodes.each { n -> sigma[n] = 0L }
                    sigma[s] = 1L
                    def dist = [:]
                    nodes.each { n -> dist[n] = -1 }
                    dist[s] = 0
                    def queue = new LinkedList()
                    queue.add(s)
                    while (!queue.isEmpty()) {
                        def v = queue.poll()
                        stack.push(v)
                        (adj[v] ?: []).each { w ->
                            if (dist[w] < 0) { queue.add(w); dist[w] = dist[v] + 1 }
                            if (dist[w] == dist[v] + 1) { sigma[w] += sigma[v]; pred[w] << v }
                        }
                    }
                    def delta = [:]
                    nodes.each { n -> delta[n] = 0.0 }
                    while (!stack.isEmpty()) {
                        def w = stack.pop()
                        pred[w].each { v ->
                            delta[v] += (sigma[v] / (double) sigma[w]) * (1.0 + delta[w])
                        }
                        if (w != s) bc[w] += delta[w]
                    }
                }
                nodes.collect { id -> [id: id, name: nameMap[id], centrality: bc[id]] }.sort { -it.centrality }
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

    public List<PageRankDto> computePageRank(int iterations) throws ExecutionException, InterruptedException {
        String script = """
                import org.apache.tinkerpop.gremlin.tinkergraph.structure.TinkerGraph
                import org.apache.tinkerpop.gremlin.process.computer.ranking.pagerank.PageRankVertexProgram
                import org.apache.tinkerpop.gremlin.structure.T
                def tg = TinkerGraph.open()
                def idMap = [:]
                g.V().hasLabel('service').project('sid','sname').by('sourceId').by('name').toList().each { m ->
                    def v = tg.addVertex(T.label, 'service', 'sourceId', m.sid, 'name', m.sname)
                    idMap[m.sid] = v
                }
                if (idMap.isEmpty()) { tg.close(); return [] }
                g.E().hasLabel('requires').project('f','t').by(outV().values('sourceId')).by(inV().values('sourceId')).toList().each { m ->
                    def fv = idMap[m.f]; def tv = idMap[m.t]
                    if (fv && tv) fv.addEdge('requires', tv)
                }
                def vp = PageRankVertexProgram.build().iterations(iters).create(tg)
                def cr = tg.compute().program(vp).submit().get()
                def result = cr.graph().traversal().V().hasLabel('service')
                    .project('id','name','score').by('sourceId').by('name').by(PageRankVertexProgram.PAGE_RANK).toList()
                cr.graph().close()
                tg.close()
                result
                """;

        List<Result> results = gremlinClient.submit(script, Map.of("iters", iterations)).all().get();
        return results.stream()
                .map(r -> {
                    @SuppressWarnings("unchecked")
                    Map<Object, Object> m = (Map<Object, Object>) r.getObject();
                    long id = ((Number) m.get("id")).longValue();
                    String name = String.valueOf(m.get("name"));
                    double pr = ((Number) m.get("score")).doubleValue();
                    return new PageRankDto(id, name, pr);
                })
                .sorted(Comparator.comparingDouble(PageRankDto::pageRank).reversed())
                .toList();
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
