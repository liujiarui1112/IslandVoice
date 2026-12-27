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
    static Room wool(String mode,Object arena,String side,boolean fallen,String phase,boolean seriesStarted){
        if(!"WOOL".equals(mode))return wool(mode,arena,side,fallen);
        if(phase==null)return BLOCKED;
        return switch(phase){
            case "WAITING" -> PUBLIC;
            case "FROZEN" -> seriesStarted?wool(mode,arena,side,fallen):PUBLIC;
            case "LIVE","INTERMISSION","VICTORY" -> wool(mode,arena,side,fallen);
            default -> BLOCKED;
        };
    }
    static Room wool(String mode,Object arena,String side,boolean fallen){
        if(mode==null)return BLOCKED;
        // Duel participants intentionally keep the lobby, even while spectating.
        if(!"WOOL".equals(mode))return PUBLIC;
        if(arena==null||side==null)return BLOCKED;
        return switch(side){
            case "RED" -> new Room(TEAM,"羊毛争霸",new Instance(arena),"R",fallen);
            case "BLUE" -> new Room(TEAM,"羊毛争霸",new Instance(arena),"B",fallen);
            default -> BLOCKED;
        };
    }
    boolean sameMatch(Room other){
        return other!=null&&scope==TEAM&&other.scope==TEAM&&game.equals(other.game)&&match.equals(other.match);
    }
    static Room combine(Room beds,Room wool){
        if(beds==null||wool==null)return BLOCKED;
        if(beds.scope==LOBBY)return wool;
        if(wool.scope==LOBBY)return beds;
        // Never let a simultaneous registration relay audio between two activities.
        return BLOCKED;
    }
    /** Directed edge, evaluated per frame. No relaying via a mutual teammate. */
    boolean reaches(Room listener,int outgoing,int incoming) {
        if(listener==null||scope==OFF||scope!=listener.scope)return false;
        if(!allows(outgoing)||!listener.allows(incoming))return false;
        if(scope==LOBBY)return true;
        if(!sameMatch(listener))return false;
        if(side.equals(listener.side))return true;
        if(outgoing==TEAM_ONLY)return false;
        if(incoming==GHOST&&!fallen)return false;
        return outgoing==MATCH_ALL||outgoing==GHOST&&listener.fallen;
    }
    boolean allows(int mode){return mode==TEAM_ONLY||mode==MATCH_ALL||mode==GHOST&&fallen;}
    String title(int mode){
        if(scope!=TEAM)return title();
        return title()+" · "+switch(mode){case MATCH_ALL->"全体发言";case GHOST->"亡灵频道";default->"队内发言";};
    }
    String title(){
        if(scope==LOBBY)return "全服公共语音";
        if(scope==OFF)return "语音暂不可用";
        String color=switch(side){case "R"->"红";case "B"->"蓝";case "G"->"绿";case "Y"->"黄";default->"?";};
        return game+" · "+color+"队";
    }
}
