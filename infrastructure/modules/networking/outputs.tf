output "vpc_id" {
  value = aws_vpc.this.id
}

output "public_subnet_ids" {
  value = values(aws_subnet.public)[*].id
}

output "application_subnet_ids" {
  value = values(aws_subnet.application)[*].id
}

output "database_subnet_ids" {
  value = values(aws_subnet.database)[*].id
}

output "availability_zones" {
  value = local.azs
}

output "vpc_endpoint_security_group_id" {
  value = aws_security_group.vpc_endpoints.id
}
