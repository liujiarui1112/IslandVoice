package cn.xianjian.islandvoice.server;

import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;
import static cn.xianjian.islandvoice.protocol.VoiceWire.*;

final class VoiceTest {
    @Test void roomsAreScopedToTheActualMatchWorld(){
        UUID a=UUID.randomUUID(),b=UUID.randomUUID();
        var one=Room.beds(a+"/G");
        assertEquals(one,Room.beds(a+"/G"));
        assertNotEquals(one,Room.beds(a+"/B"));
        assertNotEquals(one,Room.beds(b+"/G"));
        assertEquals("起床战争 · 绿队",one.title());
        assertNotEquals(one,Room.PUBLIC);
        assertEquals(TEAM,one.scope());
    }
    @Test void otherGamesAreGlobalAndDoNotTakeOver(){
        assertEquals(Room.PUBLIC,Room.wool("DUEL",new Object(),"RED"));
        assertEquals(Room.PUBLIC,Room.wool("DUEL",null,null));
        assertEquals(Room.PUBLIC,Room.beds(""));
        assertEquals(Room.PUBLIC,Room.combine(Room.PUBLIC,Room.PUBLIC));
        var bed=Room.beds(UUID.randomUUID()+"/Y");
        assertEquals(bed,Room.combine(bed,Room.PUBLIC));
    }
    @Test void sameWoolArenaCoordinatesButNewInstanceMeansNewGame(){
        String first=new String("arena"),second=new String("arena");
        var one=Room.wool("WOOL",first,"BLUE");
        assertEquals(one,Room.wool("WOOL",first,"BLUE"));
        assertNotEquals(one,Room.wool("WOOL",first,"RED"));
        assertNotEquals(one,Room.wool("WOOL",second,"BLUE"));
        assertEquals("羊毛争霸 · 蓝队",one.title());
        assertEquals(one,Room.combine(Room.PUBLIC,one));
        assertNotEquals(one,Room.beds(UUID.randomUUID()+"/B"));
    }
    @Test void conflictingOrMissingOwnershipNeverFallsBackToPublic(){
        var w=Room.wool("WOOL",new Object(),"RED");
        assertEquals(Room.BLOCKED,Room.combine(Room.beds(UUID.randomUUID()+"/R"),w));
        assertEquals(Room.BLOCKED,Room.combine(Room.BLOCKED,Room.PUBLIC));
        assertEquals(Room.BLOCKED,Room.combine(Room.PUBLIC,Room.BLOCKED));
        assertEquals(Room.BLOCKED,Room.beds(null));
        assertEquals(Room.BLOCKED,Room.beds("red"));
        assertEquals(Room.BLOCKED,Room.beds(UUID.randomUUID()+"/X"));
        assertEquals(Room.BLOCKED,Room.wool("WOOL",null,"RED"));
        assertEquals(Room.BLOCKED,Room.wool("WOOL",new Object(),null));
        assertEquals(Room.BLOCKED,Room.wool("WOOL",new Object(),"GREEN"));
    }
    @Test void burstAndSteadyRates(){
        var cap=new VoiceRelay.Limit();
        for(int i=0;i<6;i++)assertTrue(cap.take(0));
        assertFalse(cap.take(0));assertFalse(cap.take(0));
        assertTrue(cap.take(1));assertFalse(cap.take(1));
        for(int tick=10;tick<600;tick++){
            assertTrue(cap.take(tick));if(tick%4==0)assertTrue(cap.take(tick));
        }
    }
    @Test void onlyCompleteAudioFrames(){
        byte[] data=new byte[FRAME];
        assertTrue(valid(data));assertEquals(492,up(123,7,data).length);
        data[2]=89;assertFalse(valid(data));
        assertThrows(IllegalArgumentException.class,()->up(123,7,data));
        assertFalse(valid(new byte[FRAME-1]));
        assertFalse(valid(new byte[FRAME+1]));
    }
}
