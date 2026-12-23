# Provisioning and dashboards are copied into the image, not bind-mounted: bind mounts fail on Colima.
FROM grafana/grafana:11.2.0
COPY provisioning/ /etc/grafana/provisioning/
COPY dashboards/ /var/lib/grafana/dashboards/
