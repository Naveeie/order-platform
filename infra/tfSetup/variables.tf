variable "region" {
  type    = string
  default = "ap-south-2"
}

variable "instance_type" {
  type    = string
  default = "t3.micro"
}

variable "your_ip" {
  description = "Your public IP in CIDR form, e.g. 203.0.113.5/32. Used for SSH."
  type        = string
}