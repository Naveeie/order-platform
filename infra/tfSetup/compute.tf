# Latest Amazon Linux 2023 image for x86_64, published by Amazon.
data "aws_ami" "al2023" {
  most_recent = true
  owners      = ["amazon"]

  filter {
    name   = "name"
    values = ["al2023-ami-2023.*-x86_64"]
  }

  filter {
    name   = "virtualization-type"
    values = ["hvm"]
  }
}

# Public half of the SSH key you generate on your Mac. The private key never leaves your machine.
resource "aws_key_pair" "deployer" {
  key_name   = "order-platform"
  public_key = file(pathexpand("~/.ssh/order-platform.pub"))
}

resource "aws_instance" "app" {
  ami                    = data.aws_ami.al2023.id
  instance_type          = var.instance_type
  subnet_id              = aws_subnet.public.id
  vpc_security_group_ids = [aws_security_group.app.id]
  key_name               = aws_key_pair.deployer.key_name

  # Require IMDSv2 so a compromised app can't steal instance credentials with a simple request.
  metadata_options {
    http_endpoint = "enabled"
    http_tokens   = "required"
  }

  root_block_device {
    volume_size = 30
    volume_type = "gp3"
  }

  tags = { Name = "order-platform-app" }
}
