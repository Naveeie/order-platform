locals {
  # Ports the app needs. Management ports (9081-9083) are never opened to the internet.
  app_ports = {
    "auth"      = 8081
    "order"     = 8082
    "inventory" = 8083
  }
}

resource "aws_security_group" "app" {
  name        = "order-platform-app"
  description = "SSH and app APIs, reachable only from the owner's IP"
  vpc_id      = aws_vpc.main.id

  tags = { Name = "order-platform-app-sg" }
}

# SSH from the owner's IP only.
resource "aws_vpc_security_group_ingress_rule" "ssh" {
  security_group_id = aws_security_group.app.id
  description       = "SSH from owner"
  cidr_ipv4         = var.your_ip
  from_port         = 22
  to_port           = 22
  ip_protocol       = "tcp"
}

# Each service API port, from the owner's IP only.
resource "aws_vpc_security_group_ingress_rule" "apps" {
  for_each = local.app_ports

  security_group_id = aws_security_group.app.id
  description       = "${each.key} API from owner"
  cidr_ipv4         = var.your_ip
  from_port         = each.value
  to_port           = each.value
  ip_protocol       = "tcp"
}

# Outbound traffic is allowed. The instance must reach package mirrors, Docker registries, and AWS APIs.
resource "aws_vpc_security_group_egress_rule" "all_outbound" {
  security_group_id = aws_security_group.app.id
  description       = "All outbound"
  cidr_ipv4         = "0.0.0.0/0"
  ip_protocol       = "-1"
}
