variable "aws_region" {
  type = string
}

variable "name_prefix" {
  type = string
}

variable "vpc_cidr" {
  type    = string
  default = "10.20.0.0/16"
}

variable "enable_nat_gateway" {
  type    = bool
  default = true
}

variable "nat_gateway_count" {
  type    = number
  default = 2
}

variable "enable_interface_endpoints" {
  type    = bool
  default = true
}

variable "ecs_security_group_id" {
  type        = string
  description = "ECS task security group allowed to use interface endpoints."
  default     = ""
}

variable "tags" {
  type    = map(string)
  default = {}
}
