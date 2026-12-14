package com.auracam

import com.auracam.data.network.PrivateNetwork
import com.auracam.data.onvif.HttpAuth
import com.auracam.data.onvif.OnvifParsers
import com.auracam.data.onvif.ProfilePicker
import com.auracam.data.onvif.TargetParser
import com.auracam.data.onvif.WsDiscovery
import com.auracam.data.onvif.WsSecurity
import com.auracam.data.onvif.XmlUtil
import com.auracam.data.onvif.descendant
import com.auracam.domain.camera.CameraException
import com.auracam.domain.camera.StreamProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.net.InetAddress
import java.util.Base64

class OnvifTests {

    @Test
    fun wsSecurityDigestMatchesOasisVector() {
        // Test vector from the OASIS UsernameToken Profile 1.0 specification.
        val nonce = Base64.getDecoder().decode("LKqI6G/AikKCQrN0zqZFlg==")
        val digest = WsSecurity.digest(nonce, "2010-09-16T07:50:45Z", "userpassword")
        assertEquals("tuOSpGlFlIXsozq4HFNeeGeFLEI=", digest)
    }

    @Test
    fun httpDigestMatchesRfc2617Example() {
        val header = HttpAuth.authorization(
            challenge = "Digest realm=\"testrealm@host.com\", qop=\"auth,auth-int\", " +
                "nonce=\"dcd98b7102dd2f0e8b11d0f600bfb0c093\", opaque=\"5ccc069c403ebaf9f0171e9517f40e41\"",
            method = "GET",
            uri = "/dir/index.html",
            user = "Mufasa",
            pass = "Circle Of Life",
            cnonce = "0a4f113b",
        )
        assertNotNull(header)
        assertTrue(header!!.contains("response=\"6629fae49393a05397450978507c4ef1\""))
    }

    @Test
    fun parsesProfilesAndStreamUri() {
        val xml = """<s:Envelope xmlns:s="http://www.w3.org/2003/05/soap-envelope"><s:Body>
            <trt:GetProfilesResponse xmlns:trt="http://www.onvif.org/ver10/media/wsdl" xmlns:tt="http://www.onvif.org/ver10/schema">
              <trt:Profiles token="main" fixed="true"><tt:Name>Main</tt:Name>
                <tt:VideoEncoderConfiguration token="v1"><tt:Name>v</tt:Name><tt:Encoding>H264</tt:Encoding>
                  <tt:Resolution><tt:Width>2560</tt:Width><tt:Height>1440</tt:Height></tt:Resolution></tt:VideoEncoderConfiguration>
                <tt:PTZConfiguration token="p"><tt:Name>ptz</tt:Name></tt:PTZConfiguration></trt:Profiles>
              <trt:Profiles token="sub"><tt:Name>Sub</tt:Name>
                <tt:VideoEncoderConfiguration token="v2"><tt:Name>v</tt:Name><tt:Encoding>H264</tt:Encoding>
                  <tt:Resolution><tt:Width>640</tt:Width><tt:Height>360</tt:Height></tt:Resolution></tt:VideoEncoderConfiguration></trt:Profiles>
              <trt:Profiles token="audio"><tt:Name>NoVideo</tt:Name></trt:Profiles>
            </trt:GetProfilesResponse></s:Body></s:Envelope>"""
        val body = XmlUtil.parse(xml).descendant("GetProfilesResponse")!!
        val profiles = OnvifParsers.parseProfiles(body)
        assertEquals(2, profiles.size)
        assertEquals("main", profiles[0].token)
        assertTrue(profiles[0].hasPtz)
        assertEquals(640, profiles[1].width)
    }

    @Test
    fun defaultProfileIsLargestUpTo1280Wide() {
        val profiles = listOf(
            StreamProfile("a", "a", "H264", 2560, 1440, true),
            StreamProfile("b", "b", "H264", 1280, 720, true),
            StreamProfile("c", "c", "H264", 640, 360, true),
        )
        assertEquals("b", ProfilePicker.pickDefault(profiles).token)
        assertEquals("a", ProfilePicker.pickDefault(profiles.take(1)).token)
    }

    @Test
    fun parsesDiscoveryAnswer() {
        val xml = """<e:Envelope xmlns:e="http://www.w3.org/2003/05/soap-envelope"
            xmlns:w="http://schemas.xmlsoap.org/ws/2004/08/addressing"
            xmlns:d="http://schemas.xmlsoap.org/ws/2005/04/discovery"><e:Body><d:ProbeMatches><d:ProbeMatch>
            <w:EndpointReference><w:Address>urn:uuid:1234</w:Address></w:EndpointReference>
            <d:Scopes>onvif://www.onvif.org/name/Garden%20Cam onvif://www.onvif.org/hardware/Y335</d:Scopes>
            <d:XAddrs>http://[fe80::1]/onvif/device_service http://192.168.1.50:8899/onvif/device_service</d:XAddrs>
            </d:ProbeMatch></d:ProbeMatches></e:Body></e:Envelope>"""
        val cameras = WsDiscovery.parse(xml)
        assertEquals(1, cameras.size)
        assertEquals("Garden Cam", cameras[0].name)
        assertEquals("192.168.1.50", cameras[0].host)
        assertEquals("http://192.168.1.50:8899/onvif/device_service", cameras[0].serviceUrl)
    }

    @Test
    fun targetParserHandlesBareIpPortAndUrl() {
        assertEquals(8, TargetParser.candidates("192.168.1.50").size)
        assertTrue(TargetParser.candidates("192.168.1.50").contains("http://192.168.1.50:6688/onvif/device_service"))
        assertEquals(listOf("http://192.168.1.50:8899/onvif/device_service"), TargetParser.candidates("192.168.1.50:8899"))
        assertEquals(
            listOf("http://10.0.0.5:2020/onvif/device_service"),
            TargetParser.candidates("http://10.0.0.5:2020"),
        )
        try {
            TargetParser.candidates("rtsp://192.168.1.50/stream")
            fail("rtsp must be rejected")
        } catch (e: CameraException) {
            assertEquals(CameraException.Kind.InvalidAddress, e.kind)
        }
    }

    @Test
    fun privateNetworkPolicy() {
        fun ok(ip: String) = PrivateNetwork.isAllowed(InetAddress.getByName(ip))
        assertTrue(ok("192.168.1.5"))
        assertTrue(ok("10.1.2.3"))
        assertTrue(ok("172.20.0.1"))
        assertTrue(ok("100.100.1.1")) // Tailscale / CGNAT
        assertFalse(ok("8.8.8.8"))
        assertFalse(ok("100.128.0.1"))
        assertFalse(ok("127.0.0.1"))
    }

    @Test
    fun rewritesAdvertisedHost() {
        assertEquals(
            "http://192.168.1.50:8080/onvif/media",
            OnvifParsers.rewriteHost("http://10.9.9.9:8080/onvif/media", "http://192.168.1.50/onvif/device_service"),
        )
    }

    @Test
    fun motionNotificationDetected() {
        val xml = """<tev:PullMessagesResponse xmlns:tev="http://www.onvif.org/ver10/events/wsdl"
            xmlns:wsnt="http://docs.oasis-open.org/wsn/b-2" xmlns:tt="http://www.onvif.org/ver10/schema">
            <wsnt:NotificationMessage><wsnt:Topic>tns1:RuleEngine/CellMotionDetector/Motion</wsnt:Topic>
            <wsnt:Message><tt:Message><tt:Source><tt:SimpleItem Name="VideoSourceConfigurationToken" Value="v"/></tt:Source>
            <tt:Data><tt:SimpleItem Name="IsMotion" Value="true"/></tt:Data></tt:Message></wsnt:Message>
            </wsnt:NotificationMessage></tev:PullMessagesResponse>"""
        val list = OnvifParsers.parseNotifications(XmlUtil.parse(xml))
        assertEquals(1, list.size)
        assertTrue(list[0].isMotionActive)
    }

    @Test
    fun patrolStepsRoundTrip() {
        val steps = listOf(
            com.auracam.patrol.PatrolStep(com.auracam.patrol.PatrolStep.Kind.Preset, presetToken = "t|1", label = "Door|A", dwellMinutes = 15),
            com.auracam.patrol.PatrolStep(com.auracam.patrol.PatrolStep.Kind.Rotate, degrees = -45, dwellMinutes = 30),
            com.auracam.patrol.PatrolStep(com.auracam.patrol.PatrolStep.Kind.Home, dwellMinutes = 5),
        )
        val decoded = com.auracam.patrol.PatrolStep.decodeAll(com.auracam.patrol.PatrolStep.encodeAll(steps))
        assertEquals(3, decoded.size)
        assertEquals("t/1", decoded[0].presetToken)
        assertEquals(-45, decoded[1].degrees)
        assertEquals(5, decoded[2].dwellMinutes)
    }

    @Test
    fun quarterTurnTemplateIsFullCircle() {
        val steps = com.auracam.patrol.PatrolStep.quarterTurns(30)
        assertEquals(4, steps.size)
        assertEquals(360, steps.sumOf { it.degrees })
        assertTrue(steps.all { it.dwellMinutes == 30 })
    }

    @Test
    fun badPatrolLinesAreIgnored() {
        assertEquals(0, com.auracam.patrol.PatrolStep.decodeAll("X|1\nR|abc|5\nP|only").size)
    }
}
