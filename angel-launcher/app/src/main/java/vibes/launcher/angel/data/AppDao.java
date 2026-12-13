package vibes.launcher.angel.data;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;
import java.util.List;

@Dao
public interface AppDao {
    @Query("SELECT * FROM apps")
    List<AppEntity> getAll();

    @Query("SELECT * FROM apps WHERE packageName = :packageName")
    AppEntity getApp(String packageName);

    @Query("UPDATE apps SET isHidden = 0 WHERE packageName = :packageName")
    void unhideApp(String packageName);

    @Query("UPDATE apps SET isHidden = 0 WHERE isHidden = 1")
    void unhideAllApps();

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void insertApp(AppEntity app);

    @Query("DELETE FROM apps")
    void deleteAll();

    @Query("DELETE FROM apps WHERE packageName = :packageName")
    void deleteApp(String packageName);
}
