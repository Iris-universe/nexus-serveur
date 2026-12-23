# Les idées de bions, une par ligne

D'où elle vient (**X** = catalogue du xerboxion, **I** = ses idées), et où elle en est dans le mod. Vert : marche en vrai. Orange : à l'essai. Violet : le vrai bion n'existe pas encore.

## Capteurs

| Idée | Source | État |
| --- | --- | --- |
| Distance au laser (VL53L5CX) | X | 0.49.0, `bion-distance` |
| Ultrasons (HC-SR04) | X | 0.49.0, `bion-ultrasons` |
| Lidar (LD06, RPLIDAR C1) | X | 0.49.0, `bion-lidar` ; une seule pièce, les deux modules font la même chose |
| Radar (LD2410) | X | 0.49.0, `bion-radar` |
| Présence infrarouge (HC-SR501) | X | 0.49.0, regroupé avec le radar : même effet en jeu, et il voit aussi qui ne bouge pas |
| Être là ou pas (présence) | I | 0.49.0, `bion-radar` et l'ensemble « Lampe qui te sent » ; la version par téléphone reste dehors, elle suivrait une vraie personne |
| Caméra (Pi Camera 3, OV2640) | X | 0.49.0, `bion-camera` : elle compte, et une matrice montre son image |
| Allumer la caméra à distance | I | 0.49.0, l'ensemble « Caméra et son écran » ; à distance avec un bion radio |
| Caméra thermique (MLX90640) | X | 0.49.0, `bion-thermique` |
| Magnétomètre (MMC5983) | X | 0.49.0, `bion-magneto` : fer tout près, ou cap |
| Air (BME688, SCD41, DHT22) | X | 0.49.0, `bion-air` : température, humidité, CO₂, altitude |
| Lumière et UV (VEML7700) | X | 0.49.0, `bion-lumiere-ambiante` ; pas d'UV à part, le jeu n'en a pas : « Jour » en tient lieu |
| Gyroscope (ICM-42688-P, BMI270, MPU6050) | X | déjà là, `bion_gyro` : il sent les secousses |
| Micro (INMP441) | X | déjà là, `bion_micro` ; la face micro du xerboxion fait la même chose |
| Capteur de courant (SCT013) | I | déjà là : un clic sur un bion secteur montre les watts |
| Flamme (KY-026) | I | 0.49.0, regroupé avec `bion-thermique` |
