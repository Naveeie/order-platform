# Config is copied into the image, not bind-mounted: bind mounts fail on Colima.
FROM prom/prometheus:v2.54.1
COPY prometheus.yml /etc/prometheus/prometheus.yml
