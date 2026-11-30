def mgmt = graph.openManagement()

def pSourceId = mgmt.containsPropertyKey('sourceId') ? mgmt.getPropertyKey('sourceId') : mgmt.makePropertyKey('sourceId').dataType(Long.class).make()
if (!mgmt.containsPropertyKey('name')) { mgmt.makePropertyKey('name').dataType(String.class).make() }
if (!mgmt.containsPropertyKey('description')) { mgmt.makePropertyKey('description').dataType(String.class).make() }
if (!mgmt.containsPropertyKey('active')) { mgmt.makePropertyKey('active').dataType(Boolean.class).make() }
if (!mgmt.containsPropertyKey('status')) { mgmt.makePropertyKey('status').dataType(String.class).make() }
if (!mgmt.containsPropertyKey('bookingDate')) { mgmt.makePropertyKey('bookingDate').dataType(String.class).make() }
if (!mgmt.containsPropertyKey('createDate')) { mgmt.makePropertyKey('createDate').dataType(String.class).make() }
if (!mgmt.containsPropertyKey('capacity')) { mgmt.makePropertyKey('capacity').dataType(Integer.class).make() }
if (!mgmt.containsPropertyKey('mandatory')) { mgmt.makePropertyKey('mandatory').dataType(Boolean.class).make() }
if (!mgmt.containsPropertyKey('addedAt')) { mgmt.makePropertyKey('addedAt').dataType(String.class).make() }
if (!mgmt.containsPropertyKey('syncedAt')) { mgmt.makePropertyKey('syncedAt').dataType(String.class).make() }

if (!mgmt.containsVertexLabel('service')) { mgmt.makeVertexLabel('service').make() }
if (!mgmt.containsVertexLabel('room')) { mgmt.makeVertexLabel('room').make() }
if (!mgmt.containsVertexLabel('user')) { mgmt.makeVertexLabel('user').make() }
if (!mgmt.containsVertexLabel('booking')) { mgmt.makeVertexLabel('booking').make() }

if (!mgmt.containsEdgeLabel('requires')) { mgmt.makeEdgeLabel('requires').make() }
if (!mgmt.containsEdgeLabel('available_in')) { mgmt.makeEdgeLabel('available_in').make() }
if (!mgmt.containsEdgeLabel('booked_by')) { mgmt.makeEdgeLabel('booked_by').make() }
if (!mgmt.containsEdgeLabel('books')) { mgmt.makeEdgeLabel('books').make() }

if (mgmt.getGraphIndex('serviceBySourceId') == null) {
    mgmt.buildIndex('serviceBySourceId', Vertex.class)
        .addKey(pSourceId).indexOnly(mgmt.getVertexLabel('service')).buildCompositeIndex()
}
if (mgmt.getGraphIndex('roomBySourceId') == null) {
    mgmt.buildIndex('roomBySourceId', Vertex.class)
        .addKey(pSourceId).indexOnly(mgmt.getVertexLabel('room')).buildCompositeIndex()
}
if (mgmt.getGraphIndex('userBySourceId') == null) {
    mgmt.buildIndex('userBySourceId', Vertex.class)
        .addKey(pSourceId).indexOnly(mgmt.getVertexLabel('user')).buildCompositeIndex()
}
if (mgmt.getGraphIndex('bookingBySourceId') == null) {
    mgmt.buildIndex('bookingBySourceId', Vertex.class)
        .addKey(pSourceId).indexOnly(mgmt.getVertexLabel('booking')).buildCompositeIndex()
}

mgmt.commit()
'schema-ok'
