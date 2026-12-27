package cn.xianjian.islandvoice.server;

import java.util.UUID;
import static cn.xianjian.islandvoice.protocol.VoiceWire.*;

/** Room identity is determined only by the two games. Names and scoreboards are never identifiers. */
record Room(int scope, String game, Object match, String side, boolean fallen) {
    static final Room PUBLIC=new Room(LOBBY,"",null,"",false);
    static final Room BLOCKED=new Room(OFF,"",null,"",false);

    // WoolClash reuses its match controller. An arena instance belongs to one start,
    // even when its coordinates compare equal to a previous or simultaneous round.
    private record Instance(Object arena){
        @Override public int hashCode(){return System.identityHashCode(arena);}
        @Override public boolean equals(Object o){return o instanceof Instance other&&arena==other.arena;}
    }
    static Room beds(String key){
        if(key==null)return BLOCKED;
        if(key.isEmpty())return PUBLIC;
        boolean fallen=key.length()==40&&key.endsWith("/D");
        if((!fallen&&key.length()!=38)||key.charAt(36)!='/')return BLOCKED;
        String side=key.substring(37,38);
        if(!"RBGY".contains(side))return BLOCKED;
        try{return new Room(TEAM,"起床战争",UUID.fromString(key.substring(0,36)),side,fallen);}
        catch(IllegalArgumentException ignored){return BLOCKED;}
    }
    static Room wool(String mode,Object arena,String side){
        if(!"WOOL".equals(mode))return mode==null?BLOCKED:PUBLIC;
        if(arena==null||side==null)return BLOCKED;
        return switch(side){
            case "RED" -> new Room(TEAM,"羊毛争霸",new Instance(arena),"R",false);
            case "BLUE" -> new Room(TEAM,"羊毛争霸",new Instance(arena),"B",false);
            default -> BLOCKED;
        };
    }
    static Room combine(Room beds,Room wool){
        if(beds==null||wool==null)return BLOCKED;
        if(beds.scope==LOBBY)return wool;
        if(wool.scope==LOBBY)return beds;
        // Never let a simultaneous registration relay audio between two activities.
        return BLOCKED;
    }
    // This is deliberately a pairwise test. Hearing a fallen ally does not grant a
    // living player access to anyone else that the ally can hear.
    boolean audible(Room other){
        if(scope==OFF||other==null||scope!=other.scope)return false;
        if(equals(other))return true;
        return scope==TEAM&&game.equals("起床战争")&&game.equals(other.game)
            &&match.equals(other.match)&&(side.equals(other.side)||fallen&&other.fallen);
    }
    String title(){
        if(scope==LOBBY)return "全服公共语音";
        if(scope==OFF)return "语音暂不可用";
        String color=switch(side){case "R"->"红";case "B"->"蓝";case "G"->"绿";case "Y"->"黄";default->"?";};
        return game+" · "+color+"队"+(fallen?" + 同局阵亡者":"");
    }
}
