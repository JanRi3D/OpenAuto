package me.ri3d.openauto.carplay.network

import org.junit.Assert.*
import org.junit.Test

class CarPlayResolverTest {
    private val instance = "My iPhone.${CarPlayResolver.SERVICE}"
    private val ptr = DnsWire.Record(CarPlayResolver.SERVICE, 12, byteArrayOf(), instance, ttl = 120)
    private val srv = DnsWire.Record(instance, 33, byteArrayOf(), "phone.local.", 7001, 120)
    private val address = DnsWire.Record("Phone.local.", 1, byteArrayOf(10, 0, 0, 7), ttl = 120)
    private val requests = mutableListOf<Pair<String, Int>>()
    private val peers = mutableListOf<String>()
    private val resolver = CarPlayResolver(
        query = { name, type -> requests.add(name to type) },
        connect = { peer, port -> peers.add("${peer.hostAddress}:$port") },
    )

    @Test fun pointerOnlyAnswerTriggersServiceThenAddressLookup() {
        resolver.receive(listOf(ptr), 0)
        resolver.receive(listOf(ptr), 100)
        assertEquals(listOf(instance to 33), requests)
        resolver.receive(listOf(srv), 200)
        assertEquals(listOf(instance to 33, "phone.local." to 1), requests)
        assertTrue(peers.isEmpty())
        resolver.receive(listOf(address), 300)
        resolver.receive(listOf(address, srv, ptr), 400)
        assertEquals(listOf("10.0.0.7:7001"), peers)
    }

    @Test fun recordsInOnePacketNeverTriggerRedundantQueries() {
        resolver.receive(listOf(ptr, srv, address), 1000)
        assertTrue(requests.isEmpty())
        assertEquals(listOf("10.0.0.7:7001"), peers)
    }

    @Test fun simultaneousPhonesDoNotOverwriteEachOtherAndQueriesAreThrottled() {
        val other = "Second.${CarPlayResolver.SERVICE}"
        resolver.receive(listOf(ptr, ptr.copy(target = other)), 0)
        resolver.resolve(2999)
        assertEquals(listOf(instance to 33, other to 33), requests)
        resolver.resolve(3000)
        assertEquals(4, requests.size)
    }

    @Test fun goodbyeStopsFurtherConnectionsEvenIfAddressIsStillCached() {
        resolver.receive(listOf(ptr, srv, address), 0)
        resolver.receive(listOf(ptr.copy(ttl = 0)), 1)
        resolver.resolve(4000)
        assertTrue(requests.isEmpty())
        assertEquals(1, peers.size)
    }

    @Test fun expiredAddressIsResolvedAgainAndExpiredServiceIsNotUsed() {
        resolver.receive(listOf(ptr, srv.copy(ttl = 10), address.copy(ttl = 2)), 0)
        resolver.resolve(3000)
        assertEquals(listOf("phone.local." to 1), requests)
        resolver.receive(listOf(address), 11_000)
        assertEquals(instance to 33, requests.last())
        assertEquals(1, peers.size)
    }

    @Test fun unrelatedServiceAndMalformedAddressNeverCauseAConnection() {
        resolver.receive(listOf(ptr.copy(name = "_other._tcp.local."), srv.copy(name = "Other._other._tcp.local."), address), 0)
        assertTrue(peers.isEmpty())
        assertTrue(requests.isEmpty())
        resolver.receive(listOf(srv, address.copy(ttl = 0), address.copy(data = byteArrayOf(10))), 5000)
        assertTrue(peers.isEmpty())
        assertEquals(listOf("phone.local." to 1), requests)
    }
}
