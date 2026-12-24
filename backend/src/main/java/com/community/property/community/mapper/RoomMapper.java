package com.community.property.community.mapper;

import com.community.property.community.dto.RoomQuery;
import com.community.property.community.entity.Room;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface RoomMapper {

    List<Room> selectPage(@Param("q") RoomQuery query);

    long countPage(@Param("q") RoomQuery query);

    List<Room> selectMine(@Param("userId") Long userId);

    Room findById(@Param("id") Long id);

    int countByBuildingId(@Param("buildingId") Long buildingId);

    int countByBuildingAndRoomNo(@Param("buildingId") Long buildingId,
                                 @Param("roomNo") String roomNo,
                                 @Param("excludeId") Long excludeId);

    int countEnabledUser(@Param("userId") Long userId);

    int countRepairByRoomId(@Param("roomId") Long roomId);

    int countAppealByRoomId(@Param("roomId") Long roomId);

    int countBillByRoomId(@Param("roomId") Long roomId);

    int insert(Room room);

    int update(Room room);

    int updateCommunityByBuildingId(@Param("buildingId") Long buildingId,
                                    @Param("communityId") Long communityId);

    int deleteById(@Param("id") Long id);
}
